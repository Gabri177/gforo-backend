package com.yugao.service.business.connect;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yugao.domain.connect.ConnectClient;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.connect.ConnectClientMapper;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

/** 哪些程序能来连：我们自己的命令行、来登记过的，和用网址证明自己是谁的。 */
@Component
@RequiredArgsConstructor
public class ConnectClients {

    public static final String CLI = "gforo-cli";
    private static final String OWN = "gc_";
    private static final Pattern OWN_SHAPE = Pattern.compile(OWN + "[0-9A-Za-z]{" + Secrets.LENGTH + "}");
    private static final int MAX_REDIRECTS = 10, MAX_ID = 255;
    /** 那个网址一时打不开，上次读到的还能用这么久 */
    private static final Duration STALE = Duration.ofDays(7);

    private final ConnectClientMapper mapper;
    private final ClientPages pages;
    private final ContentGuard contentGuard;

    /** 来登记的说自己是谁。只取用得到的两样，别的不读进内存。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Wanted(@JsonProperty("redirect_uris") List<String> redirects, @JsonProperty("client_name") String name) {}

    /** site 是它用哪个网站的网址证明了自己，自己登记的没有。 */
    public record Client(String id, String name, List<String> redirects, String site) {

        boolean returnsTo(String address) {
            return address != null && redirects.stream().anyMatch(known -> ReturnAddress.matches(known, address));
        }
    }

    /** 不认识的返回 null，一时忙不过来抛 {@link ClientPages.Busy}。可能要去外面读一下，所以不要在事务里用。 */
    Client find(String id) {
        if (id == null || id.length() > MAX_ID)
            return null;
        if (OWN_SHAPE.matcher(id).matches())
            return show(mapper.selectById(id));
        if (!ClientPages.isAddress(id))
            return null;
        ConnectClient known = mapper.selectById(id);
        Date now = new Date();
        if (known != null && known.getFreshUntil() != null && known.getFreshUntil().after(now))
            return show(known);
        boolean usable = known != null && known.getFreshUntil() != null && known.getFreshUntil().getTime() + STALE.toMillis() > now.getTime();
        ClientPages.Page page;
        try {
            page = pages.read(id);
        } catch (ClientPages.Busy e) {
            if (usable)
                return show(known);
            throw e;
        }
        if (page == null)
            return usable ? show(known) : null;
        ConnectClient fresh = row(id, page.name(), page.redirects(), now);
        fresh.setFreshUntil(new Date(now.getTime() + page.fresh().toMillis()));
        mapper.save(fresh);
        return show(fresh);
    }

    /** 程序自己来登记。登记了不等于能用，还要有人在网页上点“连上”。 */
    public Client register(Wanted wanted) {
        List<String> redirects = wanted.redirects();
        if (redirects == null || redirects.isEmpty())
            throw new OAuthException("invalid_redirect_uri", "Send redirect_uris: a list with at least one address");
        if (redirects.size() > MAX_REDIRECTS)
            throw new OAuthException("invalid_redirect_uri", "At most " + MAX_REDIRECTS + " redirect_uris");
        List<String> addresses = new ArrayList<>();
        for (String address : redirects) {
            if (address == null || !ReturnAddress.allowed(address))
                throw new OAuthException("invalid_redirect_uri", "A redirect address must be https, or http on localhost, 127.0.0.1 or [::1], without a fragment, at most " + ReturnAddress.MAX + " characters");
            if (!addresses.contains(address))
                addresses.add(address);
        }
        ConnectClient client = row(OWN + Secrets.random(), wanted.name() == null ? "" : wanted.name(), addresses, new Date());
        mapper.save(client);
        return show(client);
    }

    private ConnectClient row(String id, String name, List<String> redirects, Date now) {
        ConnectClient client = new ConnectClient();
        client.setId(id);
        client.setName(name(name, redirects.get(0), id));
        client.setRedirectUris(SerializeUtil.toJson(redirects));
        client.setCreateTime(now);
        client.setUsedTime(now);
        return client;
    }

    /** 会写在代发的内容旁边。没有名字的、不能写的、装成我们自己的，换成它的主机名。 */
    private String name(String told, String redirect, String id) {
        String name = ProgramName.clean(told, ProgramName.PROGRAM);
        if (!name.isEmpty() && !ProgramName.pretends(name))
            try {
                contentGuard.words(name);
                return name;
            } catch (BusinessException ignored) {
                // 用主机名
            }
        String host = ClientPages.isAddress(id) ? URI.create(id).getHost() : ReturnAddress.place(redirect);
        return host == null || host.equals("localhost") ? "agent" : ProgramName.host(host);
    }

    private static Client show(ConnectClient client) {
        return client == null ? null : new Client(client.getId(), client.getName(), List.of(SerializeUtil.fromJson(client.getRedirectUris(), String[].class)),
                ClientPages.isAddress(client.getId()) ? URI.create(client.getId()).getHost() : null);
    }

    void used(String id) {
        mapper.used(id, new Date());
    }
}
