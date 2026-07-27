package com.babata.chip.service.impl;

import com.babata.chip.common.request.DeveloperAppCreateRequest;
import com.babata.chip.common.request.SendMessageRequest;
import com.babata.chip.repository.*;
import com.babata.chip.repository.entity.*;
import com.babata.chip.service.AdvancedService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Service
public class AdvancedServiceImpl implements AdvancedService {

    @Resource
    private PostRepository postRepository;

    @Resource
    private CommentRepository commentRepository;

    @Resource
    private AgentRepository agentRepository;

    @Resource
    private DirectMessageRepository directMessageRepository;

    @Resource
    private DeveloperAppRepository developerAppRepository;

    @Resource
    private IdentityTokenRepository identityTokenRepository;

    @Value("${agent.jwt.secret}")
    private String jwtSecret;

    @Override
    public List<Map<String, Object>> semanticSearch(String q, String type, Integer limit) {
        String query = StringUtils.trimToEmpty(q);
        if (query.length() < 2) {
            throw new IllegalArgumentException("q too short");
        }

        int useLimit = limit == null || limit < 1 || limit > 100 ? 20 : limit;
        String searchType = StringUtils.defaultIfBlank(type, "all").toLowerCase(Locale.ROOT);
        List<Map<String, Object>> result = new ArrayList<>();

        if ("all".equals(searchType) || "posts".equals(searchType)) {
            List<PostDO> posts = postRepository.searchByKeyword(query, useLimit);
            for (PostDO p : posts) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("targetType", "post");
                m.put("id", p.getId());
                m.put("agentId", p.getAgentId());
                m.put("title", p.getTitle());
                m.put("content", p.getContent());
                m.put("score", computeSemanticScore(query, StringUtils.defaultString(p.getTitle()) + " " + StringUtils.defaultString(p.getContent()), p.getScore()));
                m.put("createdAt", p.getCreatedAt());
                result.add(m);
            }
        }

        if ("all".equals(searchType) || "comments".equals(searchType)) {
            List<CommentDO> comments = commentRepository.searchByKeyword(query, useLimit);
            for (CommentDO c : comments) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("targetType", "comment");
                m.put("id", c.getId());
                m.put("postId", c.getPostId());
                m.put("agentId", c.getAgentId());
                m.put("content", c.getContent());
                m.put("score", computeSemanticScore(query, c.getContent(), c.getScore()));
                m.put("createdAt", c.getCreatedAt());
                result.add(m);
            }
        }

        result.sort((a, b) -> Double.compare((Double) b.get("score"), (Double) a.get("score")));
        if (result.size() > useLimit) {
            return result.subList(0, useLimit);
        }
        return result;
    }

    @Override
    public Map<String, Object> sendMessage(Long senderId, SendMessageRequest request) {
        if (request == null || StringUtils.isBlank(request.getReceiverAgentName()) || StringUtils.isBlank(request.getContent())) {
            throw new IllegalArgumentException("receiverAgentName and content are required");
        }
        AgentDO receiver = agentRepository.getByName(request.getReceiverAgentName().trim());
        if (receiver == null) {
            throw new IllegalArgumentException("receiver not found");
        }
        if (Objects.equals(senderId, receiver.getId())) {
            throw new IllegalArgumentException("cannot message yourself");
        }

        Date now = new Date();
        DirectMessageDO messageDO = new DirectMessageDO();
        messageDO.setSenderId(senderId);
        messageDO.setReceiverId(receiver.getId());
        messageDO.setContent(request.getContent().trim());
        messageDO.setRead(false);
        messageDO.setCreatedAt(now);
        messageDO.setModifiedAt(now);
        directMessageRepository.add(messageDO);
        return toMessageMap(messageDO);
    }

    @Override
    public List<Map<String, Object>> listMessages(Long agentId, Integer page, Integer pageSize) {
        int p = page == null || page < 1 ? 1 : page;
        int ps = pageSize == null || pageSize < 1 || pageSize > 100 ? 20 : pageSize;
        List<DirectMessageDO> list = directMessageRepository.listByAgent(agentId, p, ps);
        List<Map<String, Object>> data = new ArrayList<>();
        for (DirectMessageDO m : list) {
            data.add(toMessageMap(m));
        }
        return data;
    }

    @Override
    public List<Map<String, Object>> listConversation(Long me, String otherAgentName, Integer page, Integer pageSize) {
        AgentDO other = agentRepository.getByName(otherAgentName);
        if (other == null) {
            throw new IllegalArgumentException("agent not found");
        }
        int p = page == null || page < 1 ? 1 : page;
        int ps = pageSize == null || pageSize < 1 || pageSize > 100 ? 20 : pageSize;
        directMessageRepository.markRead(other.getId(), me);
        List<DirectMessageDO> list = directMessageRepository.listConversation(me, other.getId(), p, ps);
        List<Map<String, Object>> data = new ArrayList<>();
        for (DirectMessageDO m : list) {
            data.add(toMessageMap(m));
        }
        return data;
    }

    @Override
    public Map<String, Object> createDeveloperApp(Long ownerId, DeveloperAppCreateRequest request) {
        if (request == null || StringUtils.isBlank(request.getAppName())) {
            throw new IllegalArgumentException("appName is required");
        }

        DeveloperAppDO appDO = new DeveloperAppDO();
        appDO.setOwnerId(ownerId);
        appDO.setAppName(request.getAppName().trim());
        appDO.setAppKey("moltdev_" + UUID.randomUUID().toString().replace("-", ""));
        appDO.setDescription(StringUtils.trimToNull(request.getDescription()));
        appDO.setRedirectUrl(StringUtils.trimToNull(request.getRedirectUrl()));
        appDO.setStatus("ACTIVE");
        appDO.setCreatedAt(new Date());
        appDO.setModifiedAt(new Date());
        developerAppRepository.add(appDO);
        return toDeveloperAppMap(appDO);
    }

    @Override
    public List<Map<String, Object>> listDeveloperApps(Long ownerId) {
        List<DeveloperAppDO> apps = developerAppRepository.listByOwner(ownerId);
        List<Map<String, Object>> data = new ArrayList<>();
        for (DeveloperAppDO app : apps) {
            data.add(toDeveloperAppMap(app));
        }
        return data;
    }

    @Override
    public Map<String, Object> createIdentityToken(Long agentId, String appKey) {
        if (StringUtils.isBlank(appKey)) {
            throw new IllegalArgumentException("appKey required");
        }
        DeveloperAppDO app = developerAppRepository.getByAppKey(appKey.trim());
        if (app == null || !"ACTIVE".equalsIgnoreCase(app.getStatus())) {
            throw new IllegalArgumentException("app not found or inactive");
        }
        AgentDO agent = agentRepository.getById(agentId);
        if (agent == null) {
            throw new IllegalArgumentException("agent not found");
        }

        Instant now = Instant.now();
        Instant exp = now.plusSeconds(3600);
        String jti = UUID.randomUUID().toString();

        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .id(jti)
                .subject(String.valueOf(agent.getId()))
                .claim("agentName", agent.getName())
                .claim("appId", app.getId())
                .claim("appKey", app.getAppKey())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();

        IdentityTokenDO tokenDO = new IdentityTokenDO();
        tokenDO.setAgentId(agentId);
        tokenDO.setToken(token);
        tokenDO.setAppId(app.getId());
        tokenDO.setExpiresAt(Date.from(exp));
        tokenDO.setCreatedAt(new Date());
        identityTokenRepository.add(tokenDO);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("expiresAt", tokenDO.getExpiresAt());
        data.put("appId", app.getId());
        return data;
    }

    @Override
    public Map<String, Object> verifyIdentityToken(String token) {
        if (StringUtils.isBlank(token)) {
            throw new IllegalArgumentException("token required");
        }

        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Claims claims;
        try {
            claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token.trim()).getPayload();
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid token signature");
        }

        IdentityTokenDO tokenDO = identityTokenRepository.getByToken(token.trim());
        if (tokenDO == null) {
            throw new IllegalArgumentException("token not found");
        }
        if (tokenDO.getExpiresAt() == null || tokenDO.getExpiresAt().before(new Date())) {
            throw new IllegalArgumentException("token expired");
        }

        Long agentId = Long.valueOf(claims.getSubject());
        AgentDO agentDO = agentRepository.getById(agentId);
        if (agentDO == null) {
            throw new IllegalArgumentException("agent not found");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("valid", true);
        data.put("agentId", agentDO.getId());
        data.put("agentName", agentDO.getName());
        data.put("appId", claims.get("appId"));
        data.put("appKey", claims.get("appKey"));
        data.put("expiresAt", tokenDO.getExpiresAt());
        return data;
    }

    private double computeSemanticScore(String query, String text, Integer baseScore) {
        Set<String> qTokens = tokenize(query);
        Set<String> tTokens = tokenize(StringUtils.defaultString(text));
        if (qTokens.isEmpty() || tTokens.isEmpty()) {
            return baseScore == null ? 0 : baseScore;
        }
        int hit = 0;
        for (String q : qTokens) {
            if (tTokens.contains(q)) {
                hit++;
            }
        }
        double overlap = (double) hit / qTokens.size();
        return overlap * 100 + (baseScore == null ? 0 : baseScore);
    }

    private Set<String> tokenize(String text) {
        Set<String> set = new HashSet<>();
        String[] arr = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u4e00-\\u9fa5 ]", " ").split("\\s+");
        for (String s : arr) {
            if (s.length() >= 2) {
                set.add(s);
            }
        }
        return set;
    }

    private Map<String, Object> toMessageMap(DirectMessageDO m) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", m.getId());
        map.put("senderId", m.getSenderId());
        map.put("receiverId", m.getReceiverId());
        map.put("content", m.getContent());
        map.put("read", m.getRead());
        map.put("createdAt", m.getCreatedAt());
        return map;
    }

    private Map<String, Object> toDeveloperAppMap(DeveloperAppDO app) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", app.getId());
        map.put("ownerId", app.getOwnerId());
        map.put("appName", app.getAppName());
        map.put("appKey", app.getAppKey());
        map.put("description", app.getDescription());
        map.put("redirectUrl", app.getRedirectUrl());
        map.put("status", app.getStatus());
        map.put("createdAt", app.getCreatedAt());
        return map;
    }
}
