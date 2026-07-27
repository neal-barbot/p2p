package com.babata.chip.controller.rest;

import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import com.babata.chip.common.dto.ArticleDTO;
import com.babata.chip.common.enums.ArticleStatusEnum;
import com.babata.chip.common.enums.AuthorityEnum;
import com.babata.chip.common.enums.PermissionEnum;
import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.converter.ArticleConverter;
import com.babata.chip.repository.ArticleRepository;
import com.babata.chip.repository.entity.ArticleDO;
import com.babata.chip.util.MarkdownUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.List;
import java.util.Objects;

import static com.babata.chip.util.ResponseUtil.*;

@RestController
public class ArticleRestController {

    @Resource
    private ArticleRepository articleRepository;

    public static final String DEFAULT_COVER_IMAGE = "https://images.unsplash.com/photo-1581092580497-e0d23cbdf1dc?q=80&w=1770";

    @GetMapping("/api/article/count")
    public BaseResponse getArticleCount() {
        Integer count = articleRepository.getAllArticlesCount();
        return buildSuccessResponse(count);
    }

    @PostMapping("/api/article/add")
    public BaseResponse addArticle(@RequestParam(name = "title") String title, @RequestParam(name = "tag") String tag,
                                   @RequestParam(name = "subtitle") String subtitle, @RequestParam(name = "enTitle") String enTitle,
                                   @RequestParam(name = "privacy") String privacy, @RequestParam(name = "coverImage") String coverImage,
                                   @RequestParam(name = "content") String content, HttpServletRequest request) {
        UserContext uc = UserCache.getUserContext();
        if (uc.getAuthority() != AuthorityEnum.SUPER.getCode()) {
            return buildErrorResponse("权限不足");
        }
        ArticleDO articleDO = new ArticleDO();
        articleDO.setTitle(title);
        articleDO.setTag(tag);
        articleDO.setSubtitle(subtitle);
        articleDO.setEnTitle(enTitle);
        if (Objects.equals(privacy, "public")) {
            articleDO.setPermission(PermissionEnum.PUBLIC.getCode());
        } else {
            articleDO.setPermission(PermissionEnum.PRIVATE.getCode());
        }
        articleDO.setContentMd(content);
        articleDO.setContentText(MarkdownUtil.extractText(content));

        if (StringUtils.isBlank(coverImage)) {
            articleDO.setCoverImage(DEFAULT_COVER_IMAGE);
        }
        articleDO.setAuthor(UserCache.getUserContext().getUsername());
        articleDO.setAuthorId(UserCache.getUserContext().getUserid());
        articleDO.setCreateTime(new Date());
        articleDO.setModifyTime(new Date());
        articleDO.setReadCount(0);
        articleDO.setCoverImage(coverImage);
        articleDO.setStatus(ArticleStatusEnum.PUBLISHED.getCode());

        int res = articleRepository.addArticle(articleDO);
        if (res > 0) {
            return buildSuccessResponse();
        }
        return buildErrorResponse();
    }

    @GetMapping("/api/article/posts")
    public BaseResponse getArticlePosts(@RequestParam(defaultValue = "1") Integer page,
                                        @RequestParam(defaultValue = "9") Integer pageSize,
                                        @RequestParam(required = false) String tag,
                                        @RequestParam(required = false) String keyword) {
        if (page == null || page < 1 || pageSize == null || pageSize < 1) {
            return buildErrorResponse("page or pageSize invalid");
        }
        List<ArticleDO> articleDOList;
        int total;

        if (StringUtils.isNotBlank(keyword)) {
            // 关键词搜索
            articleDOList = articleRepository.searchArticlesByKeyword(page, pageSize, tag, keyword);
            total = articleRepository.getArticlesCountByKeywordAndTag(tag, keyword);
        } else {
            // 普通分页查询
            articleDOList = articleRepository.pageGetPublicArticlesOrderById(page, pageSize, tag);
            total = articleRepository.getArticlesCountByTag(tag);
        }

        for (ArticleDO articleDO : articleDOList) {
            if (articleDO.getContentMd() != null && articleDO.getContentMd().length() > 200) {
                articleDO.setContentMd(articleDO.getContentMd().substring(0, 200));
            }
            if (StringUtils.isBlank(articleDO.getCoverImage())) {
                articleDO.setCoverImage(DEFAULT_COVER_IMAGE);
            }
        }
        List<ArticleDTO> data = ArticleConverter.convert2ArticleDTOList(articleDOList);

        return buildSuccessPageResponse(page, pageSize, total, data);
    }

    /**
     * 搜索文章（支持标题模糊搜索）
     */
    @GetMapping("/api/article/search")
    public BaseResponse searchArticles(@RequestParam(defaultValue = "1") Integer page,
                                       @RequestParam(defaultValue = "9") Integer pageSize,
                                       @RequestParam(required = false) String tag,
                                       @RequestParam(required = false) String keyword) {
        if (page == null || page < 1 || pageSize == null || pageSize < 1) {
            return buildErrorResponse("page or pageSize invalid");
        }

        // 如果有关键词，优先使用关键词搜索
        List<ArticleDO> articleDOList;
        int total;

        if (StringUtils.isNotBlank(keyword)) {
            // 关键词搜索
            articleDOList = articleRepository.searchArticlesByKeyword(page, pageSize, tag, keyword);
            total = articleRepository.getArticlesCountByKeywordAndTag(tag, keyword);
        } else {
            // 普通分页查询
            articleDOList = articleRepository.pageGetPublicArticlesOrderById(page, pageSize, tag);
            total = articleRepository.getArticlesCountByTag(tag);
        }

        // 处理文章内容
        for (ArticleDO articleDO : articleDOList) {
            if (articleDO.getContentMd() != null && articleDO.getContentMd().length() > 200) {
                articleDO.setContentMd(articleDO.getContentMd().substring(0, 200));
            }
            if (StringUtils.isBlank(articleDO.getCoverImage())) {
                articleDO.setCoverImage(DEFAULT_COVER_IMAGE);
            }
        }

        List<ArticleDTO> data = ArticleConverter.convert2ArticleDTOList(articleDOList);
        return buildSuccessPageResponse(page, pageSize, total, data);
    }

    @PostMapping("/api/article/update")
    public BaseResponse updateArticle(@RequestParam(name = "id") Integer id, @RequestParam(name = "title") String title,
                                      @RequestParam(name = "tag") String tag, @RequestParam(name = "subtitle") String subtitle,
                                      @RequestParam(name = "enTitle") String enTitle, @RequestParam(name = "privacy") String privacy,
                                      @RequestParam(name = "coverImage") String coverImage, @RequestParam(name = "content") String content,
                                      HttpServletRequest request) {
        // 检查文章是否存在
        ArticleDO existingArticle = articleRepository.getArticleById(id);
        if (existingArticle == null) {
            return buildErrorResponse("文章不存在");
        }

        // 检查权限：只有作者可以修改自己的文章
        if (!Objects.equals(existingArticle.getAuthorId(), UserCache.getUserContext().getUserid())) {
            return buildErrorResponse("无权限修改此文章");
        }

        ArticleDO articleDO = new ArticleDO();
        articleDO.setId(id);
        articleDO.setTitle(title);
        articleDO.setTag(tag);
        articleDO.setSubtitle(subtitle);
        articleDO.setEnTitle(enTitle);
        if (Objects.equals(privacy, "public")) {
            articleDO.setPermission(PermissionEnum.PUBLIC.getCode());
        } else {
            articleDO.setPermission(PermissionEnum.PRIVATE.getCode());
        }
        articleDO.setContentMd(content);
        articleDO.setContentText(MarkdownUtil.extractText(content));
        articleDO.setCoverImage(coverImage);
        articleDO.setModifyTime(new Date());

        articleRepository.updateArticle(articleDO);
        return buildSuccessResponse();
    }

    @GetMapping("/api/article/get/{id}")
    public BaseResponse getArticleById(@PathVariable Integer id) {
        ArticleDO articleDO = articleRepository.getArticleById(id);
        if (articleDO == null) {
            return buildErrorResponse("文章不存在");
        }

        // 检查权限：非公开文章需要登录且是作者本人
        if (Objects.equals(articleDO.getPermission(), PermissionEnum.PRIVATE.getCode())) {
            if (!UserCache.getUserContext().getLoginFlag() ||
                    !Objects.equals(articleDO.getAuthorId(), UserCache.getUserContext().getUserid())) {
                return buildErrorResponse("无权限访问此文章");
            }
        }

        ArticleDTO articleDTO = ArticleConverter.convert2ArticleDTO(articleDO);
        return buildSuccessResponse(articleDTO);
    }

    @GetMapping("/api/article/{enTitle}")
    public BaseResponse getArticleByEnTitle(@PathVariable String enTitle) {
        ArticleDO articleDO = articleRepository.getArticleByEnTitle(enTitle);
        if (articleDO == null) {
            return buildErrorResponse("文章不存在");
        }

        // 检查权限：非公开文章需要登录且是作者本人
        if (Objects.equals(articleDO.getPermission(), PermissionEnum.PRIVATE.getCode())) {
            if (!UserCache.getUserContext().getLoginFlag() ||
                    !Objects.equals(articleDO.getAuthorId(), UserCache.getUserContext().getUserid())) {
                return buildErrorResponse("无权限访问此文章");
            }
        }

        ArticleDTO articleDTO = ArticleConverter.convert2ArticleDTO(articleDO);
        return buildSuccessResponse(articleDTO);
    }

    @DeleteMapping("/api/article/delete/{id}")
    public BaseResponse deleteArticle(@PathVariable Integer id, HttpServletRequest request) {
        // 检查文章是否存在
        ArticleDO existingArticle = articleRepository.getArticleById(id);
        if (existingArticle == null) {
            return buildErrorResponse("文章不存在");
        }

        // 检查权限：只有作者可以删除自己的文章
        if (!Objects.equals(existingArticle.getAuthorId(), UserCache.getUserContext().getUserid())) {
            return buildErrorResponse("无权限删除此文章");
        }

        articleRepository.deleteArticle(id);
        return buildSuccessResponse();
    }

    @GetMapping("/api/article/tags")
    public BaseResponse getAllArticleTags() {
        List<String> tags = articleRepository.getAllArticleTags();
        return buildSuccessResponse(tags);
    }

}
