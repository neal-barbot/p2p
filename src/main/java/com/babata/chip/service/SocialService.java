package com.babata.chip.service;

import com.babata.chip.common.request.CommentCreateRequest;
import com.babata.chip.common.request.PostCreateRequest;

import java.util.List;
import java.util.Map;

public interface SocialService {
    Map<String, Object> createPost(Long agentId, PostCreateRequest request);

    List<Map<String, Object>> listPosts(String sort, Integer page, Integer pageSize);

    Map<String, Object> getPost(Long id);

    boolean deletePost(Long postId, Long operatorAgentId);

    Map<String, Object> createComment(Long postId, Long agentId, CommentCreateRequest request);

    List<Map<String, Object>> listComments(Long postId, String sort);

    void votePost(Long postId, Long voterId, String voteType);

    void voteComment(Long commentId, Long voterId, String voteType);

    void follow(Long followerId, String followingAgentName);

    void unfollow(Long followerId, String followingAgentName);
}
