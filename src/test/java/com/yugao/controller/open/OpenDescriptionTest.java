package com.yugao.controller.open;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.ReactionKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.vo.open.Open;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 写给外面看的说明，要和代码一直对得上。别人的程序是照着它写的。 */
class OpenDescriptionTest {

    private final JsonNode said;

    OpenDescriptionTest() throws Exception {
        try (InputStream file = OpenController.class.getResourceAsStream("/open/openapi.json")) {
            said = new ObjectMapper().readTree(file);
        }
    }

    private static Map<String, Method> endpoints() {
        Map<String, Method> found = new TreeMap<>();
        for (Method method : OpenController.class.getDeclaredMethods()) {
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping != null && !mapping.path()[0].equals("/**"))
                for (RequestMethod verb : mapping.method())
                    assertEquals(null, found.put(verb.name().toLowerCase() + " " + mapping.path()[0], method));
        }
        return found;
    }

    private static Set<String> names(JsonNode node) {
        Set<String> names = new TreeSet<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    @Test
    void everyEndpointIsDescribedAndNothingElse() {
        Set<String> described = new TreeSet<>();
        said.get("paths").fields().forEachRemaining(path -> path.getValue().fieldNames().forEachRemaining(verb -> described.add(verb + " " + path.getKey())));
        assertEquals(endpoints().keySet(), described);
    }

    /** 除了“我是谁”、收件箱（令牌看得到什么就给什么）和说明本身，每个接口都要写明用到令牌上的哪一样，而且说明里写的是同一样 */
    @Test
    void everyEndpointAsksForTheScopeItSays() {
        Pattern scope = Pattern.compile("hasAuthority\\('scope:(\\w+)'\\)");
        endpoints().forEach((name, method) -> {
            JsonNode described = said.at("/paths/" + name.substring(name.indexOf(' ') + 1).replace("/", "~1") + "/" + name.substring(0, name.indexOf(' ')));
            PreAuthorize guard = method.getAnnotation(PreAuthorize.class);
            if (Set.of("get /me", "get /inbox", "put /inbox", "get /openapi.json").contains(name)) {
                assertTrue(guard == null && !described.has("x-scope"), name);
                return;
            }
            assertNotNull(guard, name);
            Matcher found = scope.matcher(guard.value());
            assertTrue(found.find(), name);
            assertEquals(TokenScopeEnum.of(found.group(1)).code(), described.path("x-scope").asText(), name);
            // 只看的权限，不能用来改东西
            if (found.group(1).equals("read"))
                assertTrue(name.startsWith("get "), name);
        });
    }

    @Test
    void parametersAreDescribed() {
        endpoints().forEach((name, method) -> {
            JsonNode described = said.at("/paths/" + name.substring(name.indexOf(' ') + 1).replace("/", "~1") + "/" + name.substring(0, name.indexOf(' ')) + "/parameters");
            Set<String> written = StreamSupport.stream(described.spliterator(), false).filter(one -> !one.get("in").asText().equals("path"))
                    .map(one -> one.get("name").asText()).collect(Collectors.toCollection(TreeSet::new));
            Set<String> real = new TreeSet<>();
            for (Parameter parameter : method.getParameters()) {
                RequestParam query = AnnotatedElementUtils.findMergedAnnotation(parameter, RequestParam.class);
                RequestHeader header = AnnotatedElementUtils.findMergedAnnotation(parameter, RequestHeader.class);
                if (query != null && !name.equals("post /files"))
                    real.add(query.name());
                if (header != null)
                    real.add(header.name());
            }
            assertEquals(real, written, name);
        });
    }

    /** 每样东西有哪些字段，哪些可能没有 */
    @Test
    void answersHaveTheFieldsItSays() {
        JsonNode schemas = said.at("/components/schemas");
        for (Class<?> type : Open.class.getDeclaredClasses()) {
            if (type == Open.Page.class || type == Open.Token.class)
                continue;
            JsonNode schema = schemas.get(type.getSimpleName());
            assertNotNull(schema, type.getSimpleName());
            Set<String> fields = new TreeSet<>(), always = new TreeSet<>();
            for (RecordComponent field : type.getRecordComponents()) {
                fields.add(field.getName());
                if (field.getAccessor().getAnnotation(JsonInclude.class) == null)
                    always.add(field.getName());
            }
            assertEquals(fields, names(schema.get("properties")), type.getSimpleName());
            Set<String> required = new HashSet<>();
            schema.get("required").forEach(one -> required.add(one.asText()));
            assertEquals(always, required, type.getSimpleName());
        }
        assertEquals(Set.of("items", "page", "size", "total"), names(schemas.at("/PostPage/properties")));
        assertEquals(Set.of("name", "scopes", "expiresAt"), names(schemas.at("/Me/properties/token/properties")));
    }

    @Test
    void theListsOfWordsAreComplete() {
        assertEquals(Arrays.stream(TokenScopeEnum.values()).map(TokenScopeEnum::code).toList().toString(), words("/components/schemas/Scope/enum"));
        assertEquals(Arrays.toString(ReactionKindEnum.values()), words("/paths/~1posts~1{id}~1reaction/put/requestBody/content/application~1json/schema/properties/kind/enum"));
        String codes = said.at("/components/schemas/Error/properties/error/properties/code/description").asText();
        for (ResultCodeEnum code : ResultCodeEnum.values())
            assertTrue(codes.contains(OpenErrors.of(code).code()), OpenErrors.of(code).code());
        for (OpenErrors.Body body : new OpenErrors.Body[]{OpenErrors.wrongPlace(), OpenErrors.unknownToken(true), OpenErrors.unknownToken(false)})
            assertTrue(codes.contains(body.error().code()));
    }

    private String words(String at) {
        return StreamSupport.stream(said.at(at).spliterator(), false).map(JsonNode::asText).toList().toString();
    }

    /** 通知的种类也写在说明里 */
    @Test
    void everyReferenceLeadsSomewhere() {
        String all = said.toString();
        Matcher found = Pattern.compile("#(/components/\\w+/\\w+)").matcher(all);
        int count = 0;
        while (found.find()) {
            assertTrue(!said.at(found.group(1)).isMissingNode(), found.group(1));
            count++;
        }
        assertTrue(count > 50);
    }
}
