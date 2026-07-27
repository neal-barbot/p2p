package com.babata.chip.controller.rest;

import com.babata.chip.common.AgentCache;
import com.babata.chip.common.AgentContext;
import com.babata.chip.common.request.CommentCreateRequest;
import com.babata.chip.common.request.PostCreateRequest;
import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.service.SocialService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.*;

import static com.babata.chip.util.ResponseUtil.buildErrorResponse;
import static com.babata.chip.util.ResponseUtil.buildSuccessResponse;

@RestController
public class SocialRestController {

    @Resource
    private SocialService socialService;

    @PostMapping("/api/v1/posts")
    public BaseResponse createPost(@RequestBody PostCreateRequest request) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            return buildSuccessResponse(socialService.createPost(agentId, request));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @GetMapping("/api/v1/posts")
    public BaseResponse listPosts(@RequestParam(defaultValue = "hot") String sort,
                                  @RequestParam(defaultValue = "1") Integer page,
                                  @RequestParam(defaultValue = "20") Integer pageSize) {
        return buildSuccessResponse(socialService.listPosts(sort, page, pageSize));
    }

    @GetMapping("/api/v1/posts/{id}")
    public BaseResponse getPost(@PathVariable Long id) {
        Object data = socialService.getPost(id);
        if (data == null) {
            return buildErrorResponse("post not found");
        }
        return buildSuccessResponse(data);
    }

    @DeleteMapping("/api/v1/posts/{id}")
    public BaseResponse deletePost(@PathVariable Long id) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        boolean ok = socialService.deletePost(id, agentId);
        if (!ok) {
            return buildErrorResponse("delete failed");
        }
        return buildSuccessResponse();
    }

    @PostMapping("/api/v1/posts/{id}/comments")
    public BaseResponse createComment(@PathVariable Long id, @RequestBody CommentCreateRequest request) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            return buildSuccessResponse(socialService.createComment(id, agentId, request));
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @GetMapping("/api/v1/posts/{id}/comments")
    public BaseResponse listComments(@PathVariable Long id, @RequestParam(defaultValue = "top") String sort) {
        return buildSuccessResponse(socialService.listComments(id, sort));
    }

    @PostMapping("/api/v1/posts/{id}/upvote")
    public BaseResponse upvotePost(@PathVariable Long id) {
        return votePost(id, "up");
    }

    @PostMapping("/api/v1/posts/{id}/downvote")
    public BaseResponse downvotePost(@PathVariable Long id) {
        return votePost(id, "down");
    }

    @PostMapping("/api/v1/comments/{id}/upvote")
    public BaseResponse upvoteComment(@PathVariable Long id) {
        return voteComment(id, "up");
    }

    @PostMapping("/api/v1/comments/{id}/downvote")
    public BaseResponse downvoteComment(@PathVariable Long id) {
        return voteComment(id, "down");
    }

    @PostMapping("/api/v1/agents/{name}/follow")
    public BaseResponse follow(@PathVariable String name) {
        Long agentId = currentAgentId();
        if (agentId == null || StringUtils.isBlank(name)) {
            return buildErrorResponse("invalid request");
        }
        try {
            socialService.follow(agentId, name.trim());
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    @DeleteMapping("/api/v1/agents/{name}/follow")
    public BaseResponse unfollow(@PathVariable String name) {
        Long agentId = currentAgentId();
        if (agentId == null || StringUtils.isBlank(name)) {
            return buildErrorResponse("invalid request");
        }
        try {
            socialService.unfollow(agentId, name.trim());
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    private BaseResponse votePost(Long postId, String voteType) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            socialService.votePost(postId, agentId, voteType);
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    private BaseResponse voteComment(Long commentId, String voteType) {
        Long agentId = currentAgentId();
        if (agentId == null) {
            return buildErrorResponse("unauthorized");
        }
        try {
            socialService.voteComment(commentId, agentId, voteType);
            return buildSuccessResponse();
        } catch (Exception e) {
            return buildErrorResponse(e.getMessage());
        }
    }

    private Long currentAgentId() {
        AgentContext context = AgentCache.getAgentContext();
        return context == null ? null : context.getAgentId();
    }
}
