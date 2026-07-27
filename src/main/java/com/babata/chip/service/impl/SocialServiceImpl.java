package com.babata.chip.service.impl;

import com.babata.chip.common.request.CommentCreateRequest;
import com.babata.chip.common.request.PostCreateRequest;
import com.babata.chip.repository.*;
import com.babata.chip.repository.entity.*;
import com.babata.chip.service.SocialService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class SocialServiceImpl implements SocialService {

    private static final String POST_STATUS_PUBLISHED = "PUBLISHED";
    private static final String POST_STATUS_DELETED = "DELETED";
    private static final String COMMENT_STATUS_ACTIVE = "ACTIVE";
    private static final String VOTE_TARGET_POST = "post";
    private static final String VOTE_TARGET_COMMENT = "comment";
    private static final String VOTE_UP = "up";
    private static final String VOTE_DOWN = "down";

    @Resource
    private PostRepository postRepository;

    @Resource
    private CommentRepository commentRepository;

    @Resource
    private VoteRepository voteRepository;

    @Resource
    private AgentRepository agentRepository;

    @Resource
    private FollowRepository followRepository;

    @Resource
    private SubmoltRepository submoltRepository;

    @Override
    public Map<String, Object> createPost(Long agentId, PostCreateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request required");
        }
        String postType = StringUtils.defaultIfBlank(request.getPostType(), "text").toLowerCase(Locale.ROOT);
        if (!Objects.equals(postType, "text") && !Objects.equals(postType, "link")) {
            throw new IllegalArgumentException("postType must be text/link");
        }
        if (Objects.equals(postType, "text") && StringUtils.isBlank(request.getContent())) {
            throw new IllegalArgumentException("content required for text post");
        }
        if (Objects.equals(postType, "link") && StringUtils.isBlank(request.getUrl())) {
            throw new IllegalArgumentException("url required for link post");
        }

        Date now = new Date();
        if (request.getSubmoltId() != null) {
            SubmoltDO submoltDO = submoltRepository.getById(request.getSubmoltId());
            if (submoltDO == null) {
                throw new IllegalArgumentException("submolt not found");
            }
        }
        PostDO postDO = new PostDO();
        postDO.setAgentId(agentId);
        postDO.setSubmoltId(request.getSubmoltId());
        postDO.setTitle(StringUtils.trimToNull(request.getTitle()));
        postDO.setContent(StringUtils.trimToNull(request.getContent()));
        postDO.setUrl(StringUtils.trimToNull(request.getUrl()));
        postDO.setPostType(postType);
        postDO.setUpvotes(0);
        postDO.setDownvotes(0);
        postDO.setScore(0);
        postDO.setCommentCount(0);
        postDO.setIsPinned(false);
        postDO.setStatus(POST_STATUS_PUBLISHED);
        postDO.setCreatedAt(now);
        postDO.setModifiedAt(now);
        postRepository.addPost(postDO);
        if (postDO.getSubmoltId() != null) {
            submoltRepository.updatePostCount(postDO.getSubmoltId(), 1, now);
        }
        return toPostMap(postDO);
    }

    @Override
    public List<Map<String, Object>> listPosts(String sort, Integer page, Integer pageSize) {
        String useSort = StringUtils.defaultIfBlank(sort, "hot").toLowerCase(Locale.ROOT);
        int usePage = page == null || page < 1 ? 1 : page;
        int usePageSize = pageSize == null || pageSize < 1 || pageSize > 100 ? 20 : pageSize;
        List<PostDO> posts = postRepository.listBySort(useSort, usePage, usePageSize);
        List<Map<String, Object>> data = new ArrayList<>();
        for (PostDO post : posts) {
            data.add(toPostMap(post));
        }
        return data;
    }

    @Override
    public Map<String, Object> getPost(Long id) {
        PostDO postDO = postRepository.getById(id);
        if (postDO == null || !Objects.equals(postDO.getStatus(), POST_STATUS_PUBLISHED)) {
            return null;
        }
        return toPostMap(postDO);
    }

    @Override
    public boolean deletePost(Long postId, Long operatorAgentId) {
        PostDO postDO = postRepository.getById(postId);
        if (postDO == null || !Objects.equals(postDO.getAgentId(), operatorAgentId)) {
            return false;
        }
        Date now = new Date();
        boolean ok = postRepository.updateStatus(postId, POST_STATUS_DELETED, now) > 0;
        if (ok && postDO.getSubmoltId() != null) {
            submoltRepository.updatePostCount(postDO.getSubmoltId(), -1, now);
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createComment(Long postId, Long agentId, CommentCreateRequest request) {
        if (request == null || StringUtils.isBlank(request.getContent())) {
            throw new IllegalArgumentException("content is required");
        }
        PostDO postDO = postRepository.getById(postId);
        if (postDO == null || !Objects.equals(postDO.getStatus(), POST_STATUS_PUBLISHED)) {
            throw new IllegalArgumentException("post not found");
        }

        int depth = 0;
        if (request.getParentId() != null) {
            CommentDO parent = commentRepository.getById(request.getParentId());
            if (parent == null || !Objects.equals(parent.getPostId(), postId)) {
                throw new IllegalArgumentException("invalid parentId");
            }
            depth = parent.getDepth() + 1;
            if (depth > 8) {
                throw new IllegalArgumentException("comment depth exceeds limit");
            }
        }

        Date now = new Date();
        CommentDO commentDO = new CommentDO();
        commentDO.setPostId(postId);
        commentDO.setAgentId(agentId);
        commentDO.setParentId(request.getParentId());
        commentDO.setContent(request.getContent().trim());
        commentDO.setUpvotes(0);
        commentDO.setDownvotes(0);
        commentDO.setScore(0);
        commentDO.setDepth(depth);
        commentDO.setStatus(COMMENT_STATUS_ACTIVE);
        commentDO.setCreatedAt(now);
        commentDO.setModifiedAt(now);
        commentRepository.addComment(commentDO);
        postRepository.updateCommentCount(postId, 1, now);
        return toCommentMap(commentDO);
    }

    @Override
    public List<Map<String, Object>> listComments(Long postId, String sort) {
        String useSort = StringUtils.defaultIfBlank(sort, "top").toLowerCase(Locale.ROOT);
        List<CommentDO> comments = commentRepository.listBySort(postId, useSort);
        List<Map<String, Object>> data = new ArrayList<>();
        for (CommentDO comment : comments) {
            data.add(toCommentMap(comment));
        }
        return data;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void votePost(Long postId, Long voterId, String voteType) {
        PostDO post = postRepository.getById(postId);
        if (post == null || !Objects.equals(post.getStatus(), POST_STATUS_PUBLISHED)) {
            throw new IllegalArgumentException("post not found");
        }
        if (Objects.equals(post.getAgentId(), voterId)) {
            throw new IllegalArgumentException("cannot vote your own post");
        }
        applyVote(VOTE_TARGET_POST, postId, voterId, voteType, post.getAgentId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void voteComment(Long commentId, Long voterId, String voteType) {
        CommentDO comment = commentRepository.getById(commentId);
        if (comment == null || !Objects.equals(comment.getStatus(), COMMENT_STATUS_ACTIVE)) {
            throw new IllegalArgumentException("comment not found");
        }
        if (Objects.equals(comment.getAgentId(), voterId)) {
            throw new IllegalArgumentException("cannot vote your own comment");
        }
        applyVote(VOTE_TARGET_COMMENT, commentId, voterId, voteType, comment.getAgentId());
    }

    @Override
    public void follow(Long followerId, String followingAgentName) {
        AgentDO following = agentRepository.getByName(followingAgentName);
        if (following == null) {
            throw new IllegalArgumentException("target agent not found");
        }
        if (Objects.equals(followerId, following.getId())) {
            throw new IllegalArgumentException("cannot follow yourself");
        }
        FollowDO followDO = new FollowDO();
        followDO.setFollowerId(followerId);
        followDO.setFollowingId(following.getId());
        followDO.setCreatedAt(new Date());
        followRepository.addFollow(followDO);
    }

    @Override
    public void unfollow(Long followerId, String followingAgentName) {
        AgentDO following = agentRepository.getByName(followingAgentName);
        if (following == null) {
            throw new IllegalArgumentException("target agent not found");
        }
        followRepository.deleteFollow(followerId, following.getId());
    }

    private void applyVote(String targetType, Long targetId, Long voterId, String voteType, Long targetOwnerId) {
        String normalizedVoteType = normalizeVoteType(voteType);
        VoteDO existing = voteRepository.getByAgentAndTarget(voterId, targetId, targetType);
        Date now = new Date();

        int upDelta = 0;
        int downDelta = 0;
        int scoreDelta = 0;
        int karmaDelta = 0;

        if (existing == null) {
            VoteDO voteDO = new VoteDO();
            voteDO.setAgentId(voterId);
            voteDO.setTargetId(targetId);
            voteDO.setTargetType(targetType);
            voteDO.setVoteType(normalizedVoteType);
            voteDO.setCreatedAt(now);
            voteDO.setModifiedAt(now);
            voteRepository.addVote(voteDO);

            if (Objects.equals(normalizedVoteType, VOTE_UP)) {
                upDelta = 1;
                scoreDelta = 1;
                karmaDelta = 1;
            } else {
                downDelta = 1;
                scoreDelta = -1;
                karmaDelta = -1;
            }
        } else {
            if (Objects.equals(existing.getVoteType(), normalizedVoteType)) {
                return;
            }
            voteRepository.updateVoteType(existing.getId(), normalizedVoteType, now);

            if (Objects.equals(existing.getVoteType(), VOTE_UP) && Objects.equals(normalizedVoteType, VOTE_DOWN)) {
                upDelta = -1;
                downDelta = 1;
                scoreDelta = -2;
                karmaDelta = -2;
            } else if (Objects.equals(existing.getVoteType(), VOTE_DOWN) && Objects.equals(normalizedVoteType, VOTE_UP)) {
                upDelta = 1;
                downDelta = -1;
                scoreDelta = 2;
                karmaDelta = 2;
            }
        }

        if (Objects.equals(targetType, VOTE_TARGET_POST)) {
            postRepository.updateVoteStats(targetId, upDelta, downDelta, scoreDelta, now);
        } else {
            commentRepository.updateVoteStats(targetId, upDelta, downDelta, scoreDelta, now);
        }
        if (karmaDelta != 0) {
            agentRepository.updateKarmaDelta(targetOwnerId, karmaDelta, now);
        }
    }

    private String normalizeVoteType(String voteType) {
        String normalized = StringUtils.defaultIfBlank(voteType, "").toLowerCase(Locale.ROOT);
        if (!Objects.equals(normalized, VOTE_UP) && !Objects.equals(normalized, VOTE_DOWN)) {
            throw new IllegalArgumentException("vote type must be up/down");
        }
        return normalized;
    }

    private Map<String, Object> toPostMap(PostDO post) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", post.getId());
        map.put("agentId", post.getAgentId());
        map.put("submoltId", post.getSubmoltId());
        map.put("title", post.getTitle());
        map.put("content", post.getContent());
        map.put("url", post.getUrl());
        map.put("postType", post.getPostType());
        map.put("upvotes", post.getUpvotes());
        map.put("downvotes", post.getDownvotes());
        map.put("score", post.getScore());
        map.put("commentCount", post.getCommentCount());
        map.put("isPinned", post.getIsPinned());
        map.put("status", post.getStatus());
        map.put("createdAt", post.getCreatedAt());
        return map;
    }

    private Map<String, Object> toCommentMap(CommentDO comment) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", comment.getId());
        map.put("postId", comment.getPostId());
        map.put("agentId", comment.getAgentId());
        map.put("parentId", comment.getParentId());
        map.put("content", comment.getContent());
        map.put("upvotes", comment.getUpvotes());
        map.put("downvotes", comment.getDownvotes());
        map.put("score", comment.getScore());
        map.put("depth", comment.getDepth());
        map.put("status", comment.getStatus());
        map.put("createdAt", comment.getCreatedAt());
        return map;
    }
}
