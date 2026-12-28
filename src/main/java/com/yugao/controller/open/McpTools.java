package com.yugao.controller.open;

import com.fasterxml.jackson.databind.JsonNode;
import com.yugao.dto.open.OpenRequests;
import com.yugao.enums.ReactionKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.security.TokenUser;
import com.yugao.service.business.open.OpenApi;
import com.yugao.service.business.open.Repeats;
import com.yugao.service.limiter.Limits;
import com.yugao.vo.moderation.MuteVO;
import com.yugao.vo.open.Open;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * agent 能用的工具：叫什么、要什么、给出什么样的文字。
 * 真正做事的都是 {@link OpenController} 里的方法，权限、长度、拉黑、禁言、记录都在那边；
 * 每用一个还要过一遍它自己的次数限制（{@link Call#use}）。所以和直接用开放接口完全一样，这里没有第二套规矩。
 */
@Slf4j
@Component
class McpTools {

    /** 谁在用，从哪里来，网站的网址是什么 */
    record Visitor(TokenUser me, String site, String address) {
    }

    /** 给 agent 的回答。failed 是没做成，text 说为什么、接下来怎么办 */
    record Said(String text, boolean failed) {
    }

    /** additive 是只会多出东西、不会改掉或去掉原来的；again 是再来一次也一样；open 是会碰到别人写的，或者会让别人看到 */
    private record Hints(boolean readOnly, boolean additive, boolean again, boolean open) {
        static final Hints LOOK = new Hints(true, true, true, true), OWN = new Hints(true, true, true, false), NOTE = new Hints(false, true, true, false),
                SAY = new Hints(false, true, true, true), SET = new Hints(false, true, true, true), UNDO = new Hints(false, false, true, true);
    }

    private record Arg(String name, String type, String about, boolean required, List<String> choices, Object usual) {

        static Arg number(String name, String about) {
            return new Arg(name, "integer", about, false, null, null);
        }

        static Arg text(String name, String about) {
            return new Arg(name, "string", about, false, null, null);
        }

        static Arg flag(String name, String about) {
            return new Arg(name, "boolean", about, false, null, null);
        }

        static Arg choice(String name, String about, String usual, String... choices) {
            return new Arg(name, "string", about, false, List.of(choices), usual);
        }

        Arg needed() {
            return new Arg(name, type, about, true, choices, usual);
        }

        Map<String, Object> schema() {
            Map<String, Object> schema = new LinkedHashMap<>();
            schema.put("type", type);
            schema.put("description", about);
            if (type.equals("integer"))
                schema.put("minimum", 1);
            if (choices != null)
                schema.put("enum", choices);
            if (usual != null)
                schema.put("default", usual);
            return schema;
        }
    }

    private record Tool(String name, String title, String about, Hints hints, List<Arg> args, Function<Call, McpText> run) {
    }

    /** 少了哪一样能力 */
    private static final class Missing extends RuntimeException {
        private final TokenScopeEnum scope;

        private Missing(TokenScopeEnum scope) {
            super(scope.code(), null, false, false);
            this.scope = scope;
        }
    }

    private static final Pattern SCOPE = Pattern.compile("hasAuthority\\('scope:(\\w+)'\\)");
    private static final Pattern NUMBER = Pattern.compile("[1-9]\\d{0,17}");

    /** 一页多少个 */
    private static final int POSTS = 15, FLOORS = 10, INNER = 20, PEOPLE = 20;
    /** 一次最多给多少字，够看又不会把 agent 能记住的都占满 */
    private static final int ENOUGH = 14_000, MOST = 24_000;
    /** 断了再来，多久之内一模一样的算同一次。聊天里会连着说两个“好”，所以短 */
    private static final Duration SAME_POST = Duration.ofHours(1), SAME_MESSAGE = Duration.ofMinutes(5);

    private static final String KEY_ABOUT = "Optional. Any text you make up for this one piece of writing. The same key never publishes twice, also a day later. "
            + "Without it, the very same content sent again shortly after is recognised by itself.";

    private final OpenController api;
    private final Repeats repeats;
    private final Limits limits;
    private final Validator validator;
    /** 开放接口的每个方法要哪一样能力，直接从它们身上读出来 */
    private final Map<String, TokenScopeEnum> scopes = scopes();
    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final List<Map<String, Object>> list;

    McpTools(OpenController api, Repeats repeats, Limits limits, Validator validator) {
        this.api = api;
        this.repeats = repeats;
        this.limits = limits;
        this.validator = validator;
        Arg page = Arg.number("page", "Page, from 1"), key = Arg.text("idempotency_key", KEY_ABOUT);
        Stream.of(
                new Tool("whats_new", "What is new since last time",
                        "Everything new for the person you work for since last time: private messages, notifications, and new posts and replies in what they follow. "
                                + "The forum remembers where you were, also when this is a new conversation, so call this first. "
                                + "Reading does not move the mark: call mark_seen when done, otherwise you get the same things again.", Hints.LOOK,
                        List.of(Arg.number("limit", "At most this many things, 1 to 50, usually 20"), Arg.text("after", "Go on after this position, given at the end of the last answer. Does not mark anything as seen")), this::whatsNew),
                new Tool("mark_seen", "Mark new things as seen",
                        "Confirm that you have dealt with what whats_new returned, or told the person about it. Use the position from its answer. Next time you only get later things.", Hints.NOTE,
                        List.of(Arg.text("position", "The position at the end of the answer of whats_new").needed()), this::markSeen),
                new Tool("whoami", "Who am I", "Whose account this is, and what this connection may and may not do.", Hints.OWN, List.of(), this::whoAmI),
                new Tool("list_boards", "Boards", "All boards of the forum with their ids.", Hints.LOOK, List.of(), this::boards),
                new Tool("browse_posts", "Browse posts", "A list of posts with a short excerpt each: newest, most active, most liked, from what the person follows, or from their friends.", Hints.LOOK,
                        List.of(Arg.choice("sort", "Order. following and friends show all boards", "latest", "latest", "active", "liked", "following", "friends"),
                                Arg.number("board_id", "Only this board"), Arg.text("topic", "Only posts with this topic, without #. Then sort is ignored"), page), this::browse),
                new Tool("search", "Search", "Find posts, replies, people or topics by words.", Hints.LOOK,
                        List.of(Arg.text("query", "What to look for, 1 to 100 characters").needed(), Arg.choice("type", "What to find", "posts", "posts", "replies", "people", "topics"), page), this::search),
                new Tool("read_post", "Read a post with its replies",
                        "A post and its replies, " + FLOORS + " per page. With reply_id instead: that one reply in full, with the whole exchange under it. ||text|| hides a spoiler: warn before repeating it.", Hints.LOOK,
                        List.of(Arg.number("post_id", "The post"), Arg.number("reply_id", "One reply, instead of post_id"), page, Arg.flag("newest_first", "Newest replies first"),
                                Arg.flag("only_author", "Only what the author of the post wrote")), this::readPost),
                new Tool("publish_post", "Publish a post", "Publish a new post in the name of the person, visible to everybody. Only when they want it.", Hints.SAY,
                        List.of(Arg.number("board_id", "The board, see list_boards").needed(), Arg.text("title", "At most 50 characters").needed(),
                                Arg.text("content", "Markdown, at most 5000 characters. #topic adds a topic, @name calls somebody").needed(), key), this::publish),
                new Tool("reply", "Reply", "Reply to a post, or to one reply in it, in the name of the person, visible to everybody. Only when they want it.", Hints.SAY,
                        List.of(Arg.number("post_id", "The post").needed(), Arg.text("content", "Markdown, at most 2000 characters; at most 500 with reply_to or quote").needed(),
                                Arg.number("reply_to", "Answer this reply instead of the post"), Arg.text("quote", "Talk about this one sentence, copied exactly from the post or the reply"), key), this::reply),
                new Tool("react", "Like or react", "Like a post or a reply, or react to it. A person has one reaction for each post or reply; a new one replaces it.", Hints.SET,
                        List.of(Arg.number("post_id", "The post"), Arg.number("reply_id", "Or the reply"),
                                Arg.choice("kind", "Which one", "like", Stream.concat(Stream.of("like"), Arrays.stream(ReactionKindEnum.values()).map(kind -> kind.name().toLowerCase(Locale.ROOT))).toArray(String[]::new))), this::react),
                new Tool("follow", "Follow", "Follow a post, a person, a board or a topic. New things there then appear in whats_new. Two people who follow each other are friends and can send messages.", Hints.SET,
                        List.of(Arg.number("post_id", "A post"), Arg.number("person_id", "Or a person"), Arg.number("board_id", "Or a board"), Arg.text("topic", "Or a topic, without #"),
                                Arg.flag("only_author", "For a post: only when its author writes")), call -> follow(call, true)),
                new Tool("take_back", "Take back a like, reaction or follow", "Take back a like or a reaction, or stop following. No longer following a friend ends the friendship.", Hints.UNDO,
                        List.of(Arg.choice("what", "What to take back", null, "like", "reaction", "follow").needed(), Arg.number("post_id", "On this post"), Arg.number("reply_id", "Or on this reply"),
                                Arg.number("person_id", "Or this person"), Arg.number("board_id", "Or this board"), Arg.text("topic", "Or this topic")), this::takeBack),
                new Tool("list_friends", "Friends", "Friends of the person, people who wait to be followed back, or what friends wrote lately.", Hints.LOOK,
                        List.of(Arg.choice("view", "What to show", "friends", "friends", "waiting", "activity"), Arg.text("name", "Only friends with this in their name"), page), this::friends),
                new Tool("get_person", "One person", "The profile of one member. Find the id with search type=people.", Hints.LOOK, List.of(Arg.number("person_id", "The person").needed()), this::person),
                new Tool("list_conversations", "Conversations", "Private conversations of the person, newest first, with the number of unread messages.", Hints.LOOK, List.of(page), this::conversations),
                new Tool("read_messages", "Read private messages", "Private messages with one person. Does not mark them as read.", Hints.LOOK,
                        List.of(Arg.number("person_id", "The other person").needed(), Arg.number("before", "Only messages older than this message id")), this::messages),
                new Tool("send_message", "Send a private message", "Send a private message to a friend in the name of the person. Only when they want it. Only friends can be written to.", Hints.SAY,
                        List.of(Arg.number("person_id", "The friend").needed(), Arg.text("content", "At most 500 characters").needed(), key), this::send),
                new Tool("list_notifications", "Notifications", "Notifications of the person, also older ones.", Hints.LOOK, List.of(Arg.flag("unread_only", "Only unread ones"), page), this::notices),
                new Tool("mark_read", "Mark as read", "Mark a conversation or notifications as read on the website. Only when the person has dealt with them.", Hints.NOTE,
                        List.of(Arg.number("person_id", "The conversation with this person"), Arg.number("notification_id", "Or this notification"), Arg.flag("all_notifications", "Or all notifications")), this::markRead)
        ).forEach(tool -> tools.put(tool.name(), tool));
        this.list = tools.values().stream().map(McpTools::described).toList();
    }

    private static Map<String, TokenScopeEnum> scopes() {
        Map<String, TokenScopeEnum> found = new LinkedHashMap<>();
        for (Method method : OpenController.class.getDeclaredMethods()) {
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping == null)
                continue;
            PreAuthorize guard = method.getAnnotation(PreAuthorize.class);
            Matcher scope = SCOPE.matcher(guard == null ? "" : guard.value());
            TokenScopeEnum needed = scope.find() ? TokenScopeEnum.of(scope.group(1)) : null;
            Arrays.stream(mapping.method()).forEach(verb -> found.put(verb + " " + mapping.path()[0], needed));
        }
        return found;
    }

    private static Map<String, Object> described(Tool tool) {
        Map<String, Object> schema = new LinkedHashMap<>(), properties = new LinkedHashMap<>(), hints = new LinkedHashMap<>(), all = new LinkedHashMap<>();
        tool.args().forEach(arg -> properties.put(arg.name(), arg.schema()));
        List<String> required = tool.args().stream().filter(Arg::required).map(Arg::name).toList();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty())
            schema.put("required", required);
        schema.put("additionalProperties", false);
        hints.put("title", tool.title());
        hints.put("readOnlyHint", tool.hints().readOnly());
        hints.put("destructiveHint", !tool.hints().additive());
        hints.put("idempotentHint", tool.hints().again());
        hints.put("openWorldHint", tool.hints().open());
        all.put("name", tool.name());
        all.put("title", tool.title());
        all.put("description", tool.about());
        all.put("inputSchema", schema);
        all.put("annotations", hints);
        return all;
    }

    /** 每个人看到的都一样，顺序也不变。用不了的也列出来，用的时候会说怎么才能用 */
    List<Map<String, Object>> list() {
        return list;
    }

    boolean has(String name) {
        return tools.containsKey(name);
    }

    Said run(String name, JsonNode arguments, Visitor visitor) {
        Tool tool = tools.get(name);
        try {
            String text = tool.run().apply(new Call(tool, arguments, visitor)).toString();
            return new Said(text.length() <= MOST ? text : text.substring(0, MOST) + "\n(cut here, it was too long)", false);
        } catch (RuntimeException e) {
            return new Said(why(e, tool, visitor), true);
        }
    }

    // —— 一次使用

    /** 一次使用：给了什么，能不能做。agent 常把数字写成文字、把不填的写成 null，这些都认；名字写错了要告诉它有哪些。 */
    private final class Call {

        private final Visitor visitor;
        private final Tool tool;
        private final Map<String, Object> given = new LinkedHashMap<>();

        private Call(Tool tool, JsonNode arguments, Visitor visitor) {
            this.tool = tool;
            this.visitor = visitor;
            Map<String, Arg> known = tool.args().stream().collect(Collectors.toMap(Arg::name, Function.identity()));
            arguments.fields().forEachRemaining(field -> {
                Arg arg = known.get(field.getKey());
                if (arg == null)
                    throw new OpenApi.Refused("There is no argument " + McpText.quoted(field.getKey(), 40) + ". " + tool.name() + " takes: "
                            + (tool.args().isEmpty() ? "nothing" : tool.args().stream().map(Arg::name).collect(Collectors.joining(", "))));
                if (!field.getValue().isNull())
                    given.put(arg.name(), read(arg, field.getValue()));
            });
            tool.args().stream().filter(arg -> arg.required() && !given.containsKey(arg.name())).findFirst().ifPresent(arg -> {
                throw new OpenApi.Refused(arg.name() + " is required: " + arg.about());
            });
        }

        private static Object read(Arg arg, JsonNode value) {
            String text = value.asText().strip();
            switch (arg.type()) {
                case "integer" -> {
                    if (value.isContainerNode() || value.isBoolean() || !NUMBER.matcher(text).matches())
                        throw new OpenApi.Refused(arg.name() + " must be a whole number from 1");
                    return Long.valueOf(text);
                }
                case "boolean" -> {
                    if (!value.isBoolean() && !text.equals("true") && !text.equals("false"))
                        throw new OpenApi.Refused(arg.name() + " must be true or false");
                    return text.equals("true");
                }
                default -> {
                    if (value.isContainerNode())
                        throw new OpenApi.Refused(arg.name() + " must be a text");
                    if (arg.choices() != null && !arg.choices().contains(text.toLowerCase(Locale.ROOT)))
                        throw new OpenApi.Refused(arg.name() + " must be one of: " + String.join(", ", arg.choices()));
                    return arg.choices() != null ? text.toLowerCase(Locale.ROOT) : value.asText();
                }
            }
        }

        private Long id(String name) {
            return (Long) given.get(name);
        }

        /** 空的当成没填 */
        private String text(String name) {
            Object value = given.get(name);
            if (value == null)
                return tool.args().stream().filter(arg -> arg.name().equals(name)).map(Arg::usual).filter(Objects::nonNull).map(Object::toString).findFirst().orElse(null);
            return value.toString().isBlank() ? null : value.toString();
        }

        private boolean flag(String name) {
            return Boolean.TRUE.equals(given.get(name));
        }

        private int number(String name, int usual) {
            Long value = id(name);
            return value == null ? usual : (int) Math.min(value, 100_000);
        }

        /** 几样里正好选一样 */
        private String one(String... names) {
            List<String> chosen = Arrays.stream(names).filter(name -> given.containsKey(name) && !Boolean.FALSE.equals(given.get(name))).toList();
            if (chosen.size() != 1)
                throw new OpenApi.Refused("give exactly one of: " + String.join(", ", names));
            return chosen.get(0);
        }

        private boolean may(TokenScopeEnum scope) {
            return visitor.me().can(scope);
        }

        /** 用开放接口的哪一个。先看这条连接有没有这样能力，再按那个接口自己的规矩算一次次数 */
        private void use(String endpoint) {
            if (!scopes.containsKey(endpoint))
                throw new IllegalStateException("No endpoint " + endpoint);
            TokenScopeEnum scope = scopes.get(endpoint);
            if (scope != null && !may(scope))
                throw new Missing(scope);
            String[] parts = endpoint.split(" ");
            Limits.Wait wait = limits.request(parts[0], OpenErrors.PATH + parts[1], visitor.me(), visitor::address);
            if (wait != null)
                throw new BusinessException(ResultCodeEnum.TOO_MANY_ACTIONS, wait);
        }

        private McpText answer() {
            return new McpText(visitor.site());
        }

        private String site(String path) {
            return visitor.site() + path;
        }
    }

    // —— 没做成

    /** 接在“这条连接还不能……”后面；第二个是网页上那个开关的名字 */
    private static String[] ability(TokenScopeEnum scope) {
        return switch (scope) {
            case READ -> new String[]{"read posts, boards and friends", "Read posts, boards and your profile"};
            case POST -> new String[]{"publish posts and replies", "Post and reply"};
            case MESSAGE -> new String[]{"read or send private messages", "Read and send messages"};
            case UPLOAD -> new String[]{"upload files", "Upload photos, videos and files"};
            case REACT -> new String[]{"like, react or follow", "Like, react and follow"};
            case NOTIFY -> new String[]{"see notifications", "Read notifications and mark them read"};
        };
    }

    /** 去哪里打开。连接在网页上点一下就行，令牌做好以后改不了，要另外做一个 */
    private static String allow(Visitor visitor, String what) {
        return visitor.me().getConnectionId() != null ? "open " + visitor.site() + "/connect, choose this connection and switch on " + what
                : "make a new token with " + what + " at " + visitor.site() + "/settings/tokens, because a token cannot be changed afterwards";
    }

    /** 写给 agent 看，也会被它转告给人：为什么不行，接下来谁做什么。 */
    private static String why(RuntimeException problem, Tool tool, Visitor visitor) {
        if (problem instanceof Missing missing) {
            String[] words = ability(missing.scope);
            return "This connection is not allowed to " + words[0] + " yet, and only the person you work for can change that. Ask them to " + allow(visitor, "\"" + words[1] + "\"")
                    + ". After that, call " + tool.name() + " again.";
        }
        if (problem instanceof OpenApi.Refused)
            return "Not done: " + problem.getMessage();
        if (problem instanceof AccessDeniedException)
            return "Not done: the account of the person you work for has no permission for this on this forum. Trying again does not help.";
        if (problem instanceof BusinessException business)
            return "Not done: " + reason(business, visitor);
        log.error("工具 {} 出错", tool.name(), problem);
        return "Something went wrong on the forum's side." + (tool.hints().readOnly() ? " Try again in a moment."
                : " It is not certain whether it was done. Try again in a moment with exactly the same content: it is not done twice.");
    }

    private static String reason(BusinessException problem, Visitor visitor) {
        return switch (OpenErrors.of(problem.getResultCode()).code()) {
            case "rate_limited" -> "too many at once." + (problem.getData() instanceof Limits.Wait wait
                    ? wait.day() ? " The limit for today is used up. It works again in about " + Math.max(1, wait.seconds() / 3600) + " hours." : " Wait " + wait.seconds() + " seconds, then try again." : " Wait a minute, then try again.");
            case "not_friends" -> "private messages can only be sent to friends, that is two people who follow each other. See list_friends.";
            case "waiting_for_reply" -> "the other person has not answered yet. No more messages can be sent to them until they do.";
            case "blocked" -> problem.getMessage() + ".";
            case "muted" -> "the person you work for may not write at the moment" + (problem.getData() instanceof MuteVO mute ? ", until " + mute.until() : "") + ". Trying again does not help.";
            case "duplicate_content" -> "exactly the same was published a moment ago. Check with read_post or browse_posts before you try again.";
            case "content_not_allowed" -> "the text has a word that is not allowed on this forum.";
            case "quote_not_found" -> "quote is not in the original text. Copy a sentence exactly, without formatting.";
            case "post_locked" -> "this post is locked, nobody can reply.";
            case "still_running" -> "the same thing is being published right now by another call. Look with read_post in a minute before trying again.";
            case "key_reused" -> "this idempotency_key was already used for something else. Use a new one.";
            case "not_found" -> switch (problem.getResultCode()) {
                case COMMENT_NOT_FOUND, COMMENT_TARGET_NOT_FOUND, COMMENT_ENTITY_NOT_FOUND -> "there is no such reply here. It may have been deleted, or it belongs to another post.";
                case POST_NOT_FOUND -> "there is no such post. It may have been deleted.";
                case USER_NOT_FOUND, USER_DELETED -> "there is no such person. Find people with search type=people.";
                case BOARD_NOT_FOUND, BOARD_NOT_EXISTS -> "there is no such board. See list_boards.";
                default -> problem.getMessage() + ".";
            };
            case "invalid_token" -> "this connection has ended. Ask the person to open " + visitor.site() + "/connect.";
            default -> problem.getMessage() + ".";
        };
    }

    private <T> T checked(T request) {
        Set<ConstraintViolation<T>> wrong = validator.validate(request);
        if (!wrong.isEmpty())
            throw new OpenApi.Refused(wrong.iterator().next().getMessage());
        return request;
    }

    /** 发东西。断在半路又来一次的，给上次的结果；另一次还没做完，等它一会儿 */
    private <T> ResponseEntity<T> once(Call call, String what, Object request, Duration within, Function<String, ResponseEntity<T>> send) {
        String given = call.text("idempotency_key"), key = given != null ? given : repeats.again(what, request, within);
        for (int tries = 1; ; tries++) {
            try {
                return send.apply(key);
            } catch (BusinessException e) {
                if (e.getResultCode() != ResultCodeEnum.IDEMPOTENCY_BUSY || tries == 10)
                    throw e;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BusinessException(ResultCodeEnum.IDEMPOTENCY_BUSY);
            }
        }
    }

    private static String done(ResponseEntity<?> answer, String first, String again) {
        return answer.getHeaders().containsKey(OpenController.REPLAYED)
                ? "This was already done before, so nothing new was sent: " + again + ". To really send the same text once more, use a new idempotency_key."
                : first;
    }

    // —— 上次之后有什么新的

    private static String leftOut(String type) {
        return switch (type) {
            case "message" -> "private messages (see list_conversations)";
            case "notification" -> "notifications (see list_notifications)";
            case "post" -> "posts (see browse_posts with sort=following)";
            default -> "replies (see read_post)";
        };
    }

    private McpText whatsNew(Call call) {
        call.use("GET /inbox");
        String after = call.text("after");
        Open.Inbox found = placed("after", () -> api.inbox(call.number("limit", 20), after == null ? null : after.strip()));
        McpText text = call.answer();
        String hidden = Stream.of(TokenScopeEnum.MESSAGE, TokenScopeEnum.NOTIFY, TokenScopeEnum.READ).filter(scope -> !call.may(scope))
                .map(scope -> scope == TokenScopeEnum.MESSAGE ? "private messages" : scope == TokenScopeEnum.NOTIFY ? "notifications" : "new posts and replies").collect(Collectors.joining(", "));
        String missing = hidden.isEmpty() ? null : "Not included, because this connection may not see it: " + hidden + ". The person can " + allow(call.visitor, "it") + ".";
        // 离开太久，前面有一段没有补。不说的话，它会以为自己什么都没错过
        if (!found.skipped().isEmpty())
            text.line("Your person was away for long. Older ones were left out here: " + found.skipped().stream().map(McpTools::leftOut).collect(Collectors.joining("; ")) + ".");
        if (found.items().isEmpty()) {
            text.line(found.more() ? "Nothing for your person so far, but not everything was looked through yet. Call whats_new again." : "Nothing new since last time.");
            text.line("Older things are in list_notifications, list_conversations and browse_posts. A new connection starts at the moment it is first used.");
            return missing == null ? text : text.line(missing);
        }
        text.line(McpText.OTHERS + (found.items().stream().anyMatch(item -> item.type().equals("message")) ? " Private messages are confidential: do not repeat them in posts or to anybody else unless the person asks for it." : "")).gap();
        // 同一条回复，通知里说过了就不再说一遍
        Set<Long> told = new HashSet<>();
        found.items().stream().map(Open.Event::data).filter(Open.Notice.class::isInstance).map(Open.Notice.class::cast).map(Open.Notice::replyId).filter(Objects::nonNull).forEach(told::add);
        String next = found.next();
        boolean more = found.more();
        String last = null;
        for (Open.Event item : found.items()) {
            int before = text.length();
            event(text, item, told);
            if (last != null && text.length() > ENOUGH) {
                text.backTo(before);
                next = last;
                more = true;
                break;
            }
            last = item.id();
        }
        text.gap().line("Position: " + next);
        text.line("When your person knows about these or you have dealt with them, call mark_seen with this position. Until then you get them again, also in a new conversation.");
        if (more)
            text.line("There is more: call whats_new with after=" + next + " to go on without marking anything.");
        return missing == null ? text : text.line(missing);
    }

    /** 位置写错了，说清楚从哪里抄 */
    private static <T> T placed(String name, Supplier<T> work) {
        try {
            return work.get();
        } catch (OpenApi.Refused e) {
            throw new OpenApi.Refused(name + " is not a position. Copy it exactly from the end of the answer of whats_new");
        }
    }

    private static void event(McpText text, Open.Event item, Set<Long> told) {
        if (item.data() instanceof Open.Notice notice) {
            text.notice(notice, "[notification " + notice.id() + "] ");
        } else if (item.data() instanceof Open.PostItem post) {
            text.line("New post about a topic your person follows:").post(post);
        } else if (item.data() instanceof Open.ReplyHit reply) {
            if (!told.contains(reply.id()))
                text.line("[reply " + reply.id() + "] " + McpText.who(reply.author()) + " wrote in post " + reply.postId() + " " + McpText.quoted(reply.postTitle(), 80) + ", which your person follows · "
                        + McpText.time(reply.createdAt())).said(reply.content(), 400, "read_post reply_id=" + reply.id());
        } else if (item.data() instanceof Map<?, ?> chat && chat.get("message") instanceof Open.Message message && chat.get("from") instanceof Open.User from) {
            text.line("[message " + message.id() + "] private, from " + McpText.who(from) + " · " + McpText.time(message.createdAt()) + McpText.via(message.via())).said(message.content(), 600);
        }
    }

    private McpText markSeen(Call call) {
        call.use("PUT /inbox");
        String position = call.text("position");
        if (position == null)
            throw new OpenApi.Refused("position is empty. Copy it from the end of the answer of whats_new");
        placed("position", () -> {
            api.seen(checked(new OpenRequests.Seen(position.strip())));
            return null;
        });
        return call.answer().line("Done. whats_new now only returns later things.");
    }

    private McpText whoAmI(Call call) {
        call.use("GET /me");
        Open.Me me = api.me();
        List<String> can = new ArrayList<>(), cannot = new ArrayList<>();
        for (TokenScopeEnum scope : TokenScopeEnum.values())
            (call.may(scope) ? can : cannot).add(ability(scope)[0]);
        McpText text = call.answer().line("You work for " + McpText.who(new Open.User(me.id(), me.username(), me.name(), null, null, null)) + " on this forum: " + call.site("/user/" + me.id()))
                .line("This connection is called " + McpText.quoted(me.token().name(), 60) + ". What it publishes is marked with that name.").line("It may: " + String.join("; ", can) + ".");
        if (!cannot.isEmpty())
            text.line("It may not: " + String.join("; ", cannot) + ". To change that, the person can " + allow(call.visitor, "what is missing") + ".");
        return text;
    }

    // —— 看

    private McpText boards(Call call) {
        call.use("GET /boards");
        McpText text = call.answer().line(McpText.OTHERS).gap();
        for (Open.Board board : api.boards()) {
            text.line("[board " + board.id() + "] " + McpText.quoted(board.name(), 60) + " · " + McpText.count(board.posts(), "post") + (board.anonymous() ? " · anonymous: nobody sees who wrote, also not you" : "")
                    + (board.closesAt() == null ? "" : " · closes " + McpText.time(board.closesAt()))).said(board.description(), 160);
        }
        return text;
    }

    private static McpText links(McpText text, Call call) {
        return text.line("Address of a post: " + call.site("/post/") + "ID");
    }

    private McpText browse(Call call) {
        String topic = call.text("topic"), sort = call.text("sort");
        Long board = call.id("board_id");
        int page = call.number("page", 1);
        Open.Page<Open.PostItem> found;
        if (topic != null) {
            call.use("GET /topics/{name}/posts");
            found = api.topicPosts(topic.strip().replaceFirst("^#", ""), page, POSTS);
        } else {
            call.use("GET /feed");
            found = api.feed(sort, board, page, POSTS);
        }
        String again = "browse_posts" + (topic != null ? " topic=" + McpText.quoted(topic, 60) : " sort=" + sort + (board == null ? "" : " board_id=" + board));
        return posts(call, found, again);
    }

    private static McpText posts(Call call, Open.Page<Open.PostItem> found, String again) {
        McpText text = call.answer();
        if (found.items().isEmpty())
            return text.line("No posts here.");
        text.line(McpText.OTHERS).gap();
        found.items().forEach(text::post);
        return links(text.gap().pages(found.page(), found.size(), found.total(), again), call);
    }

    @SuppressWarnings("unchecked")
    private McpText search(Call call) {
        String query = call.text("query"), type = call.text("type");
        int page = call.number("page", 1);
        if (query == null)
            throw new OpenApi.Refused("query must have 1 to 100 characters");
        String again = "search type=" + type + " query=" + McpText.quoted(query, 100);
        if (type.equals("topics")) {
            call.use("GET /topics");
            McpText text = call.answer();
            List<Open.Topic> found = api.topics(query.strip().replaceFirst("^#", ""), PEOPLE);
            if (found.isEmpty())
                return text.line("No topics found.");
            found.forEach(topic -> text.line(McpText.quoted("#" + topic.name(), 60) + " · " + McpText.count(topic.posts(), "post") + ", " + McpText.count(topic.replies(), "reply")));
            return text.line("Posts of a topic: browse_posts topic=NAME");
        }
        call.use("GET /search");
        Open.Page<?> found = api.search(query, type, page, POSTS);
        if (type.equals("posts"))
            return posts(call, (Open.Page<Open.PostItem>) found, again);
        McpText text = call.answer();
        if (found.items().isEmpty())
            return text.line(type.equals("people") ? "Nobody found." : "No replies found.");
        if (type.equals("people")) {
            found.items().forEach(person -> text.line(McpText.who((Open.User) person)));
            return text.line("More about one: get_person person_id=ID");
        }
        text.line(McpText.OTHERS).gap();
        for (Open.ReplyHit reply : (List<Open.ReplyHit>) found.items())
            text.line("[reply " + reply.id() + "] " + McpText.who(reply.author()) + McpText.at(reply.postId(), reply.postTitle(), null) + " · " + McpText.time(reply.createdAt()))
                    .said(reply.content(), 300, "read_post reply_id=" + reply.id());
        return links(text.gap().pages(found.page(), found.size(), found.total(), again), call);
    }

    private McpText readPost(Call call) {
        if (call.one("post_id", "reply_id").equals("reply_id"))
            return readReply(call);
        call.use("GET /posts/{id}");
        int page = call.number("page", 1);
        boolean newest = call.flag("newest_first"), only = call.flag("only_author");
        Open.Post post = api.post(call.id("post_id"), page, FLOORS, newest, only);
        McpText text = head(call, post);
        if (page == 1) {
            text.said(post.content(), 6000);
            inner(text, post.comments(), "Written directly under the post", 3);
        }
        Open.Page<Open.Reply> replies = post.replies();
        text.gap().line(replies.total() == 0 ? only ? "The author has not written any replies." : "No replies yet."
                : (only ? "Replies of the author" : "Replies") + ", " + (newest ? "newest" : "oldest") + " first, " + replies.total() + " in all:");
        // 楼很长的时候每层少给一点，一页还是完整的一页
        int room = Math.max(200, Math.min(700, (ENOUGH - text.length()) / Math.max(1, replies.items().size()) - 250));
        for (Open.Reply floor : replies.items()) {
            text.reply(floor, room, "read_post reply_id=" + floor.id());
            inner(text, floor.replies(), "Answers to reply " + floor.id(), text.length() > ENOUGH ? 0 : 2);
        }
        if (replies.total() > 0)
            text.gap().pages(page, FLOORS, replies.total(), "read_post post_id=" + post.id() + (newest ? " newest_first=true" : "") + (only ? " only_author=true" : ""));
        return text;
    }

    private static McpText head(Call call, Open.Post post) {
        return call.answer().line(McpText.OTHERS).gap()
                .line("[post " + post.id() + "] " + McpText.quoted(post.title(), 80) + " by " + McpText.who(post.author()) + " · board " + post.boardId() + " · " + McpText.time(post.createdAt())
                        + McpText.likes(post.likes(), post.reactions()) + (post.liked() ? " · liked by your person" : "") + (post.following() ? " · followed by your person" : "")
                        + McpText.marks(post.pinned(), post.featured(), post.locked(), post.play()) + McpText.via(post.via()))
                .line(call.site(post.url()));
    }

    /** 楼里的回复：先给几条，其余的说在哪里看 */
    private static void inner(McpText text, List<Open.Reply> replies, String title, int shown) {
        if (replies == null || replies.isEmpty())
            return;
        text.line(title + ": " + replies.size() + (replies.size() > shown ? ". All of them: read_post reply_id=" + replies.get(0).id() : ""));
        replies.stream().limit(shown).forEach(reply -> text.reply(reply, 160, "read_post reply_id=" + reply.id()));
    }

    private McpText readReply(Call call) {
        call.use("GET /replies/{id}");
        Long id = call.id("reply_id");
        Open.Post post = api.reply(id);
        McpText text = head(call, post);
        Open.Reply floor = post.replies().items().isEmpty() ? null : post.replies().items().get(0);
        List<Open.Reply> inside = floor == null ? post.comments() : floor.replies();
        if (floor == null) {
            text.gap().line("Written directly under the post, oldest first, " + inside.size() + " in all:");
        } else {
            text.gap().line("Reply number " + post.replies().page() + " of " + post.replies().total() + " in this post:").reply(floor, 6000, null);
            text.gap().line(inside.isEmpty() ? "No answers to it yet." : "Answers to it, oldest first, " + inside.size() + " in all:");
        }
        int at = 0;
        while (at < inside.size() && !inside.get(at).id().equals(id))
            at++;
        int page = call.number("page", at < inside.size() ? at / INNER + 1 : 1);
        inside.stream().skip((long) (page - 1) * INNER).limit(INNER).forEach(reply -> text.reply(reply, reply.id().equals(id) ? 2000 : 500, "read_post reply_id=" + reply.id()));
        return inside.size() <= INNER ? text : text.gap().pages(page, INNER, inside.size(), "read_post reply_id=" + id);
    }

    // —— 写

    private McpText publish(Call call) {
        call.use("POST /posts");
        OpenRequests.NewPost post = checked(new OpenRequests.NewPost(call.id("board_id"), call.text("title"), call.text("content")));
        ResponseEntity<Open.Created> done = once(call, "post", post, SAME_POST, key -> api.publish(post, key));
        Open.Created made = done.getBody();
        String where = "post " + made.id() + ", " + call.site(made.url());
        return call.answer().line(done(done, "Published: " + where, where));
    }

    private McpText reply(Call call) {
        call.use("POST /posts/{id}/replies");
        Long post = call.id("post_id");
        OpenRequests.NewReply reply = checked(new OpenRequests.NewReply(call.text("content"), call.id("reply_to"), call.text("quote")));
        ResponseEntity<Open.Created> done = once(call, "reply " + post, reply, SAME_POST, key -> api.reply(post, reply, key));
        Open.Created made = done.getBody();
        String where = "reply " + made.id() + " in post " + post + ", " + call.site(made.url());
        return call.answer().line(done(done, "Published: " + where, where));
    }

    private McpText send(Call call) {
        call.use("POST /conversations/{userId}/messages");
        Long to = call.id("person_id");
        OpenRequests.NewMessage message = checked(new OpenRequests.NewMessage(call.text("content")));
        ResponseEntity<Open.Message> done = once(call, "message " + to, message, SAME_MESSAGE, key -> api.send(to, message, key));
        String where = "message " + done.getBody().id() + " to person " + to;
        return call.answer().line(done(done, "Sent: " + where, where));
    }

    private McpText react(Call call) {
        boolean post = call.one("post_id", "reply_id").equals("post_id");
        Long id = call.id(post ? "post_id" : "reply_id");
        String kind = call.text("kind"), base = post ? "PUT /posts/{id}/" : "PUT /replies/{id}/";
        if (kind.equals("like")) {
            call.use(base + "like");
            if (post)
                api.likePost(id);
            else
                api.likeReply(id);
        } else {
            call.use(base + "reaction");
            OpenRequests.NewReaction reaction = new OpenRequests.NewReaction(ReactionKindEnum.valueOf(kind.toUpperCase(Locale.ROOT)));
            if (post)
                api.reactToPost(id, reaction);
            else
                api.reactToReply(id, reaction);
        }
        return call.answer().line("Done: " + kind + " on " + (post ? "post " : "reply ") + id + ".");
    }

    private McpText follow(Call call, boolean on) {
        String what = call.one("post_id", "person_id", "board_id", "topic"), verb = on ? "PUT " : "DELETE ";
        Long id = what.equals("topic") ? null : call.id(what);
        switch (what) {
            case "post_id" -> {
                call.use(verb + "/posts/{id}/follow");
                if (on)
                    api.followPost(id, new OpenRequests.FollowPost(call.flag("only_author")));
                else
                    api.unfollowPost(id);
            }
            case "person_id" -> {
                call.use(verb + "/users/{id}/follow");
                if (on)
                    api.followUser(id);
                else
                    api.unfollowUser(id);
            }
            case "board_id" -> {
                call.use(verb + "/boards/{id}/follow");
                if (on)
                    api.followBoard(id);
                else
                    api.unfollowBoard(id);
            }
            default -> {
                call.use(verb + "/topics/{name}/follow");
                String topic = topic(call);
                if (on)
                    api.followTopic(topic);
                else
                    api.unfollowTopic(topic);
            }
        }
        String target = what.equals("topic") ? "topic " + McpText.quoted(topic(call), 60) : what.replace("_id", " ") + id;
        return call.answer().line("Done: your person " + (on ? "now follows " : "no longer follows ") + target + ".");
    }

    private static String topic(Call call) {
        String topic = call.text("topic");
        if (topic == null)
            throw new OpenApi.Refused("topic must not be empty");
        return topic.strip().replaceFirst("^#", "");
    }

    private McpText takeBack(Call call) {
        String what = call.text("what");
        if (what.equals("follow"))
            return follow(call, false);
        boolean post = call.one("post_id", "reply_id").equals("post_id"), like = what.equals("like");
        Long id = call.id(post ? "post_id" : "reply_id");
        call.use("DELETE /" + (post ? "posts" : "replies") + "/{id}/" + what);
        if (post && like)
            api.unlikePost(id);
        else if (post)
            api.takeBackPostReaction(id);
        else if (like)
            api.unlikeReply(id);
        else
            api.takeBackReplyReaction(id);
        return call.answer().line("Done: took back the " + what + " on " + (post ? "post " : "reply ") + id + ".");
    }

    // —— 人、私信、通知

    private McpText friends(Call call) {
        String view = call.text("view"), name = call.text("name");
        int page = call.number("page", 1);
        McpText text = call.answer();
        if (view.equals("activity")) {
            call.use("GET /friends/activity");
            List<Open.Activity> found = api.activity(page, POSTS);
            if (found.isEmpty())
                return text.line("Nothing from friends here.");
            text.line(McpText.OTHERS).gap();
            for (Open.Activity one : found)
                text.line((one.replyId() == null ? "[post " + one.postId() + "] " + McpText.who(one.user()) + " published " + McpText.quoted(one.postTitle(), 80)
                        : "[reply " + one.replyId() + "] " + McpText.who(one.user()) + " replied" + McpText.at(one.postId(), one.postTitle(), null)) + " · " + McpText.time(one.createdAt())).said(one.excerpt(), 200);
            return links(found.size() < POSTS ? text : text.gap().line("Older: list_friends view=activity page=" + (page + 1)), call);
        }
        boolean friends = view.equals("friends");
        call.use(friends ? "GET /friends" : "GET /friends/waiting");
        Open.Page<Open.Friend> found = friends ? api.friends(name == null ? "" : name, page, PEOPLE) : api.waiting(page, PEOPLE);
        if (found.items().isEmpty())
            return text.line(friends ? "No friends here. Two people who follow each other are friends." : "Nobody is waiting to be followed back.");
        found.items().forEach(friend -> text.line(McpText.who(friend.user()) + (friend.online() == null ? "" : friend.online() ? " · online" : " · offline") + " · since " + McpText.time(friend.since())));
        text.gap().pages(page, PEOPLE, found.total(), "list_friends view=" + view + (name == null || !friends ? "" : " name=" + McpText.quoted(name, 40)));
        return friends ? text : text.line("These people follow your person. follow person_id=ID makes them friends.");
    }

    private McpText person(Call call) {
        call.use("GET /users/{id}");
        Open.Profile found = api.user(call.id("person_id"));
        return call.answer().line(McpText.OTHERS).gap()
                .line(McpText.who(new Open.User(found.id(), found.username(), found.name(), null, null, null)) + " · here since " + McpText.time(found.joinedAt()) + " · follows " + found.following() + ", followed by " + found.followers()
                        + (found.friend() ? " · a friend of your person" : found.followedByMe() ? " · your person follows them" : found.followsMe() ? " · follows your person" : "")
                        + (found.online() == null ? "" : found.online() ? " · online" : " · offline"))
                .said(found.bio(), 500).line(call.site("/user/" + found.id()));
    }

    private McpText conversations(Call call) {
        call.use("GET /conversations");
        int page = call.number("page", 1);
        Open.Page<Open.Conversation> found = api.conversations(page, PEOPLE);
        McpText text = call.answer();
        if (found.items().isEmpty())
            return text.line("No conversations.");
        text.line(McpText.PRIVATE).gap();
        for (Open.Conversation chat : found.items())
            text.line(McpText.who(chat.user()) + (chat.unread() == 0 ? "" : " · " + chat.unread() + " unread") + " · last message " + (chat.lastMessage().mine() ? "from your person" : "from them") + ", "
                    + McpText.time(chat.lastMessage().createdAt())).said(chat.lastMessage().content(), 120);
        return text.gap().pages(page, PEOPLE, found.total(), "list_conversations").line("Read one: read_messages person_id=ID");
    }

    private McpText messages(Call call) {
        call.use("GET /conversations/{userId}/messages");
        Long person = call.id("person_id");
        Open.Messages found = api.messages(person, call.id("before"), PEOPLE);
        McpText text = call.answer();
        if (found.items().isEmpty())
            return text.line("No messages here.");
        text.line(McpText.PRIVATE).gap().line("With person " + person + ", oldest first:");
        List<Open.Message> messages = new ArrayList<>(found.items());
        Collections.reverse(messages);
        messages.forEach(message -> text.message(message, "person " + person));
        return found.more() ? text.gap().line("Older: read_messages person_id=" + person + " before=" + messages.get(0).id()) : text;
    }

    private McpText notices(Call call) {
        call.use("GET /notifications");
        boolean unread = call.flag("unread_only");
        int page = call.number("page", 1);
        Open.Page<Open.Notice> found = api.notices(unread, page, PEOPLE);
        McpText text = call.answer();
        if (found.items().isEmpty())
            return text.line(unread ? "No unread notifications." : "No notifications.");
        text.line(McpText.OTHERS).gap();
        found.items().forEach(notice -> text.notice(notice, "[notification " + notice.id() + (notice.read() ? "" : ", unread") + "] "));
        return text.gap().pages(page, PEOPLE, found.total(), "list_notifications" + (unread ? " unread_only=true" : ""));
    }

    private McpText markRead(Call call) {
        String what = call.one("person_id", "notification_id", "all_notifications");
        switch (what) {
            case "person_id" -> {
                call.use("PUT /conversations/{userId}/read");
                api.readMessages(call.id(what));
            }
            case "notification_id" -> {
                call.use("PUT /notifications/{id}/read");
                api.readNotice(call.id(what));
            }
            default -> {
                call.use("PUT /notifications/read");
                api.readAllNotices();
            }
        }
        return call.answer().line("Done, marked as read.");
    }
}
