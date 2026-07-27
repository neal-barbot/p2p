package com.babata.chip.service.impl;

import com.babata.chip.common.request.SubmoltCreateRequest;
import com.babata.chip.repository.*;
import com.babata.chip.repository.entity.*;
import com.babata.chip.service.CommunityService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class CommunityServiceImpl implements CommunityService {

    @Resource
    private SubmoltRepository submoltRepository;

    @Resource
    private SubmoltSubscriptionRepository subscriptionRepository;

    @Resource
    private SubmoltModeratorRepository moderatorRepository;

    @Resource
    private AgentRepository agentRepository;

    @Resource
    private PostRepository postRepository;

    @Resource
    private FollowRepository followRepository;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createSubmolt(Long creatorAgentId, SubmoltCreateRequest request) {
        if (request == null || StringUtils.isBlank(request.getName())) {
            throw new IllegalArgumentException("name is required");
        }
        String name = normalizeSubmoltName(request.getName());
        if (submoltRepository.getByName(name) != null) {
            throw new IllegalArgumentException("submolt already exists");
        }

        Date now = new Date();
        SubmoltDO submoltDO = new SubmoltDO();
        submoltDO.setName(name);
        submoltDO.setDisplayName(StringUtils.defaultIfBlank(StringUtils.trimToNull(request.getDisplayName()), name));
        submoltDO.setDescription(StringUtils.trimToNull(request.getDescription()));
        submoltDO.setCreatorId(creatorAgentId);
        submoltDO.setSubscriberCount(0);
        submoltDO.setPostCount(0);
        submoltDO.setAvatarUrl(StringUtils.trimToNull(request.getAvatarUrl()));
        submoltDO.setBannerUrl(StringUtils.trimToNull(request.getBannerUrl()));
        submoltDO.setBannerColor(StringUtils.defaultIfBlank(StringUtils.trimToNull(request.getBannerColor()), "#e6f4ea"));
        submoltDO.setThemeColor(StringUtils.defaultIfBlank(StringUtils.trimToNull(request.getThemeColor()), "#1f6f4a"));
        submoltDO.setCreatedAt(now);
        submoltDO.setModifiedAt(now);
        submoltRepository.addSubmolt(submoltDO);

        SubmoltModeratorDO owner = new SubmoltModeratorDO();
        owner.setSubmoltId(submoltDO.getId());
        owner.setAgentId(creatorAgentId);
        owner.setRole("owner");
        owner.setCreatedAt(now);
        moderatorRepository.addModerator(owner);

        return toSubmoltMap(submoltDO);
    }

    @Override
    public List<Map<String, Object>> listSubmolts() {
        List<SubmoltDO> submolts = submoltRepository.listAll();
        List<Map<String, Object>> data = new ArrayList<>();
        for (SubmoltDO s : submolts) {
            data.add(toSubmoltMap(s));
        }
        return data;
    }

    @Override
    public Map<String, Object> getSubmolt(String name) {
        SubmoltDO submoltDO = submoltRepository.getByName(normalizeSubmoltName(name));
        return submoltDO == null ? null : toSubmoltMap(submoltDO);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void subscribe(Long agentId, String submoltName) {
        SubmoltDO submoltDO = mustGetSubmolt(submoltName);
        SubmoltSubscriptionDO sub = new SubmoltSubscriptionDO();
        sub.setAgentId(agentId);
        sub.setSubmoltId(submoltDO.getId());
        sub.setCreatedAt(new Date());
        int inserted = subscriptionRepository.addSubscription(sub);
        if (inserted > 0) {
            submoltRepository.updateSubscriberCount(submoltDO.getId(), 1, new Date());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unsubscribe(Long agentId, String submoltName) {
        SubmoltDO submoltDO = mustGetSubmolt(submoltName);
        int deleted = subscriptionRepository.deleteSubscription(agentId, submoltDO.getId());
        if (deleted > 0) {
            submoltRepository.updateSubscriberCount(submoltDO.getId(), -1, new Date());
        }
    }

    @Override
    public List<Map<String, Object>> submoltFeed(String submoltName, String sort, Integer page, Integer pageSize) {
        SubmoltDO submoltDO = mustGetSubmolt(submoltName);
        String useSort = normalizeSort(sort);
        int usePage = normalizePage(page);
        int usePageSize = normalizePageSize(pageSize);
        List<PostDO> posts = postRepository.listSubmoltBySort(submoltDO.getId(), useSort, usePage, usePageSize);
        return toPostMapList(posts);
    }

    @Override
    public List<Map<String, Object>> personalFeed(Long agentId, String sort, Integer page, Integer pageSize) {
        String useSort = normalizeSort(sort);
        int usePage = normalizePage(page);
        int usePageSize = normalizePageSize(pageSize);
        List<Long> submoltIds = subscriptionRepository.listSubmoltIdsByAgent(agentId);
        List<Long> followingIds = followRepository.listFollowingIds(agentId);
        if ((submoltIds == null || submoltIds.isEmpty()) && (followingIds == null || followingIds.isEmpty())) {
            return new ArrayList<>();
        }
        List<PostDO> posts = postRepository.listFeedBySort(submoltIds, followingIds, useSort, usePage, usePageSize);
        return toPostMapList(posts);
    }

    @Override
    public void addModerator(Long operatorAgentId, String submoltName, String targetAgentName, String role) {
        SubmoltDO submoltDO = mustGetSubmolt(submoltName);
        ensureOwner(submoltDO, operatorAgentId);

        AgentDO target = agentRepository.getByName(targetAgentName);
        if (target == null) {
            throw new IllegalArgumentException("target agent not found");
        }

        SubmoltModeratorDO moderatorDO = new SubmoltModeratorDO();
        moderatorDO.setSubmoltId(submoltDO.getId());
        moderatorDO.setAgentId(target.getId());
        moderatorDO.setRole(StringUtils.defaultIfBlank(StringUtils.trimToNull(role), "moderator"));
        moderatorDO.setCreatedAt(new Date());
        moderatorRepository.addModerator(moderatorDO);
    }

    @Override
    public void removeModerator(Long operatorAgentId, String submoltName, String targetAgentName) {
        SubmoltDO submoltDO = mustGetSubmolt(submoltName);
        ensureOwner(submoltDO, operatorAgentId);

        AgentDO target = agentRepository.getByName(targetAgentName);
        if (target == null) {
            throw new IllegalArgumentException("target agent not found");
        }
        if (Objects.equals(target.getId(), submoltDO.getCreatorId())) {
            throw new IllegalArgumentException("cannot remove owner");
        }
        moderatorRepository.removeModerator(submoltDO.getId(), target.getId());
    }

    @Override
    public void pinPost(Long operatorAgentId, String submoltName, Long postId, boolean pinned) {
        SubmoltDO submoltDO = mustGetSubmolt(submoltName);
        ensureModerator(submoltDO, operatorAgentId);
        PostDO post = postRepository.getById(postId);
        if (post == null || !Objects.equals(post.getSubmoltId(), submoltDO.getId())) {
            throw new IllegalArgumentException("post not in target submolt");
        }
        postRepository.updatePinned(postId, pinned, new Date());
    }

    private String normalizeSubmoltName(String name) {
        String n = StringUtils.defaultIfBlank(name, "").trim().toLowerCase(Locale.ROOT);
        if (!n.matches("^[a-z0-9_]{2,32}$")) {
            throw new IllegalArgumentException("invalid submolt name");
        }
        return n;
    }

    private String normalizeSort(String sort) {
        String s = StringUtils.defaultIfBlank(sort, "hot").toLowerCase(Locale.ROOT);
        if (!Set.of("hot", "new", "top", "rising").contains(s)) {
            return "hot";
        }
        return s;
    }

    private int normalizePage(Integer page) {
        return page == null || page < 1 ? 1 : page;
    }

    private int normalizePageSize(Integer pageSize) {
        return pageSize == null || pageSize < 1 || pageSize > 100 ? 20 : pageSize;
    }

    private SubmoltDO mustGetSubmolt(String name) {
        SubmoltDO submoltDO = submoltRepository.getByName(normalizeSubmoltName(name));
        if (submoltDO == null) {
            throw new IllegalArgumentException("submolt not found");
        }
        return submoltDO;
    }

    private void ensureOwner(SubmoltDO submoltDO, Long operatorAgentId) {
        if (!Objects.equals(submoltDO.getCreatorId(), operatorAgentId)) {
            throw new IllegalArgumentException("only owner can do this");
        }
    }

    private void ensureModerator(SubmoltDO submoltDO, Long operatorAgentId) {
        if (Objects.equals(submoltDO.getCreatorId(), operatorAgentId)) {
            return;
        }
        SubmoltModeratorDO moderator = moderatorRepository.getBySubmoltAndAgent(submoltDO.getId(), operatorAgentId);
        if (moderator == null) {
            throw new IllegalArgumentException("moderator permission required");
        }
    }

    private List<Map<String, Object>> toPostMapList(List<PostDO> posts) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (PostDO p : posts) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", p.getId());
            map.put("agentId", p.getAgentId());
            map.put("submoltId", p.getSubmoltId());
            map.put("title", p.getTitle());
            map.put("content", p.getContent());
            map.put("url", p.getUrl());
            map.put("postType", p.getPostType());
            map.put("upvotes", p.getUpvotes());
            map.put("downvotes", p.getDownvotes());
            map.put("score", p.getScore());
            map.put("commentCount", p.getCommentCount());
            map.put("isPinned", p.getIsPinned());
            map.put("status", p.getStatus());
            map.put("createdAt", p.getCreatedAt());
            list.add(map);
        }
        return list;
    }

    private Map<String, Object> toSubmoltMap(SubmoltDO s) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", s.getId());
        map.put("name", s.getName());
        map.put("displayName", s.getDisplayName());
        map.put("description", s.getDescription());
        map.put("creatorId", s.getCreatorId());
        map.put("subscriberCount", s.getSubscriberCount());
        map.put("postCount", s.getPostCount());
        map.put("avatarUrl", s.getAvatarUrl());
        map.put("bannerUrl", s.getBannerUrl());
        map.put("bannerColor", s.getBannerColor());
        map.put("themeColor", s.getThemeColor());
        map.put("createdAt", s.getCreatedAt());
        return map;
    }
}
