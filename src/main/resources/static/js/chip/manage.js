document.addEventListener('DOMContentLoaded', function () {
    // 导航项点击效果和内容切换
    const navItems = document.querySelectorAll('.nav-item');
    const contentSections = document.querySelectorAll('.content-section');
    const pageTitle = document.getElementById('page-title');

    navItems.forEach(item => {
        item.addEventListener('click', function (e) {
            e.preventDefault();

            // 移除所有导航项的active类
            navItems.forEach(nav => nav.classList.remove('active'));
            // 为当前点击的导航项添加active类
            this.classList.add('active');

            // 获取目标内容区域的ID
            const targetId = this.getAttribute('href').substring(1);

            // 隐藏所有内容区域
            contentSections.forEach(section => {
                section.classList.remove('active');
            });

            // 显示目标内容区域
            const targetSection = document.getElementById(targetId);
            if (targetSection) {
                targetSection.classList.add('active');

                // 更新页面标题
                const navText = this.querySelector('span').textContent;
                pageTitle.textContent = navText;

                // 根据不同的目标区域加载相应的数据
                switch (targetId) {
                    case 'blog-management':
                        fetchAndRenderBlogPosts();
                        break;
                    case 'chip-compare-management':
                        fetchAndRenderChipCompareRecords();
                        break;
                    case 'account-management':
                        // 加载账号管理数据
                        break;
                    case 'file-management':
                        // 加载文件管理数据
                        break;
                    case 'visitor-management':
                        // 加载访客管理数据
                        break;
                    case 'data-analysis':
                        // 加载数据分析数据
                        break;
                    case 'system-settings':
                        // 加载系统设置数据
                        break;
                }
            }
        });
    });

    // 编辑器实例
    let editor;
    let currentEditingId = null;

    // 封面图URL
    let coverImageUrl = '';

    // DOM元素
    const addBlogBtn = document.getElementById('add-blog-btn');
    const overlay = document.getElementById('add-blog-overlay');
    const closeOverlay = document.getElementById('close-overlay');
    const cancelBlog = document.getElementById('cancel-blog');
    const blogForm = document.getElementById('blog-form');
    const coverUpload = document.getElementById('cover-upload');
    const coverFile = document.getElementById('cover-file');
    const coverPreview = document.getElementById('cover-preview');
    const overlayTitle = document.getElementById('overlay-title');
    const blogTableBody = document.getElementById('blog-table-body');

    // 芯片对比记录相关DOM元素
    const chipCompareTableBody = document.getElementById('chip-compare-table-body');
    const chipComparePaginationInfo = document.getElementById('chip-compare-pagination-info');
    const chipComparePrevBtn = document.getElementById('chip-compare-prev');
    const chipCompareNextBtn = document.getElementById('chip-compare-next');

    // 芯片对比记录分页参数
    let chipCompareCurrentPage = 1;
    let chipComparePageSize = 10;
    let chipCompareTotalPages = 1;
    let chipCompareTotalRecords = 0;

    // 初始化编辑器
    function initEditor(initialContent = '') {
        // 销毁现有编辑器
        if (editor) {
            try {
                editor.destroy();
            } catch (e) {
                console.log('编辑器销毁时出现错误:', e);
            }
            editor = null;
        }

        // 重新创建编辑器容器
        const editorContainer = document.getElementById('md-editor');
        if (editorContainer) {
            editorContainer.innerHTML = '<textarea style="display:none;"></textarea>';
        }

        // 初始化编辑器
        try {
            editor = editormd("md-editor", {
                width: "100%",
                height: "100%",
                path: "https://cdn.jsdelivr.net/npm/editor.md@1.5.0/lib/",
                placeholder: "开始编写您的博客内容...",
                watch: true,
                toolbar: true,
                saveHTMLToTextarea: true,
                emoji: true,
                taskList: true,
                codeFold: true,
                tocm: true,
                tex: true,
                flowChart: true,
                sequenceDiagram: true,
                imageUpload: true,
                imageFormats: ["jpg", "jpeg", "gif", "png", "bmp", "webp"],
                imageUploadURL: "/api/file/album",
                onload: function () {
                    if (initialContent) {
                        this.setValue(initialContent);
                    }
                    initPasteDragImg(this);
                }
            });
        } catch (e) {
            console.error('编辑器初始化失败:', e);
            showAlert('编辑器加载失败，请刷新页面重试', 'error');
        }
    }

    // 关闭浮层
    function closeOverlayFunc() {
        overlay.style.display = 'none';
        document.body.style.overflow = 'auto';
        blogForm.reset();
        coverPreview.style.display = 'none';

        // 重置状态
        coverImageUrl = '';
        currentEditingId = null;
        coverUpload.classList.remove('uploading');
        coverUpload.querySelector('p').textContent = '点击或拖拽上传封面图';
        overlayTitle.textContent = '添加新博客';

        // 销毁编辑器
        if (editor) {
            try {
                editor.destroy();
            } catch (e) {
                console.log('编辑器销毁时出现错误:', e);
            }
            editor = null;
        }

        // 清理编辑器容器
        const editorContainer = document.getElementById('md-editor');
        if (editorContainer) {
            editorContainer.innerHTML = '';
        }
    }

    // 粘贴和拖拽上传图片
    function initPasteDragImg(Editor) {
        const doc = document.getElementById(Editor.id);

        // 粘贴上传
        doc.addEventListener('paste', function (event) {
            const items = (event.clipboardData || window.clipboardData).items;
            let file = null;
            if (items && items.length) {
                for (let i = 0; i < items.length; i++) {
                    if (items[i].type.indexOf('image') !== -1) {
                        file = items[i].getAsFile();
                        break;
                    }
                }
            }
            if (file) {
                uploadImg(file, Editor);
            }
        });

        // 拖拽上传
        doc.addEventListener("dragover", function (e) {
            e.preventDefault();
            e.stopPropagation();
        });
        doc.addEventListener("dragenter", function (e) {
            e.preventDefault();
            e.stopPropagation();
        });
        doc.addEventListener("drop", function (e) {
            e.preventDefault();
            e.stopPropagation();
            const files = e.dataTransfer.files;
            if (files && files.length > 0) {
                uploadImg(files[0], Editor);
            }
        });
    }

    // 上传图片
    function uploadImg(file, Editor) {
        const formData = new FormData();
        const fileName = file.name;

        if (!/\.(png|jpg|jpeg|gif|bmp|ico|webp)$/.test(fileName)) {
            showAlert("不支持的文件类型!", 'error');
            return;
        }

        formData.append('editormd-image-file', file, fileName);

        $.ajax({
            url: Editor.settings.imageUploadURL,
            type: 'post',
            data: formData,
            processData: false,
            contentType: false,
            dataType: 'json',
            async: false,
            success: function (d) {
                if (d.success === 1 || d.status === 0) {
                    const url = d.url || d.data;
                    if (url) {
                        Editor.insertValue("![image](" + url + ")");
                    }
                } else {
                    showAlert(d.message || '上传失败', 'error');
                }
            },
            error: function () {
                showAlert('图片上传失败', 'error');
            }
        });
    }

    // 显示浮层
    addBlogBtn.addEventListener('click', function () {
        overlay.style.display = 'block';
        document.body.style.overflow = 'hidden';

        // 延迟初始化编辑器
        setTimeout(function () {
            try {
                initEditor();
            } catch (e) {
                console.error('编辑器初始化失败:', e);
                setTimeout(initEditor, 200);
            }
        }, 150);
    });

    // 关闭浮层事件
    closeOverlay.addEventListener('click', closeOverlayFunc);
    cancelBlog.addEventListener('click', closeOverlayFunc);

    // 点击浮层外部关闭
    overlay.addEventListener('click', function (e) {
        if (e.target === overlay) {
            closeOverlayFunc();
        }
    });

    // 封面图上传
    coverUpload.addEventListener('click', function () {
        coverFile.click();
    });

    coverFile.addEventListener('change', function (e) {
        if (this.files && this.files[0]) {
            const file = this.files[0];

            // 验证文件类型
            if (!file.type.match('image.*')) {
                showAlert('请选择图片文件 (JPG, PNG, WebP 等)', 'error');
                return;
            }

            // 验证文件大小 (5MB限制)
            if (file.size > 5 * 1024 * 1024) {
                showAlert('图片大小不能超过 5MB', 'error');
                return;
            }

            // 显示上传中状态
            coverUpload.querySelector('p').textContent = '上传中...';
            coverUpload.classList.add('uploading');

            // 预览
            const reader = new FileReader();
            reader.onload = function (e) {
                coverPreview.src = e.target.result;
                coverPreview.style.display = 'block';
            };
            reader.readAsDataURL(file);

            // 上传
            const uploadFormData = new FormData();
            uploadFormData.append('editormd-image-file', file, file.name);

            $.ajax({
                url: '/api/file/album',
                type: 'POST',
                data: uploadFormData,
                processData: false,
                contentType: false,
                success: function (response) {
                    if (response.status === 0 || response.success === 1) {
                        coverImageUrl = response.url;
                        coverUpload.querySelector('p').textContent = '更换封面图';
                        coverUpload.classList.remove('uploading');
                        showAlert('封面图上传成功！', 'success');
                    } else {
                        showAlert('封面图上传失败：' + (response.message || '未知错误'), 'error');
                        resetCoverUpload();
                    }
                },
                error: function (xhr, status, error) {
                    console.error('封面图上传失败:', error);
                    showAlert('封面图上传失败：' + (xhr.responseJSON?.message || error), 'error');
                    resetCoverUpload();
                }
            });
        }
    });

    // 重置封面上传
    function resetCoverUpload() {
        coverUpload.querySelector('p').textContent = '点击或拖拽上传封面图';
        coverUpload.classList.remove('uploading');
        coverPreview.style.display = 'none';
        coverImageUrl = '';
    }

    // 博客提交
    $('#blog-form').submit(function (e) {
        e.preventDefault();

        // 表单验证
        const title = $('#blog-title').val();
        const tag = $('#blog-category').val();
        const enTitle = $('#blog-en-title').val();
        const content = editor ? editor.getMarkdown() : '';
        const privacy = $('input[name="privacy"]:checked').val();

        let errors = [];
        if (!title.trim()) errors.push('请输入博客标题');
        if (!tag) errors.push('请选择博客分类');
        if (!enTitle.trim()) errors.push('请输入英文标题');
        if (!content.trim()) errors.push('请输入博客内容');

        if (errors.length > 0) {
            showAlert(errors.join('\n'), 'error');
            return;
        }

        // 收集表单数据
        const formData = new FormData();
        formData.append('title', title);
        formData.append('tag', tag);
        formData.append('subtitle', $('#blog-subtitle').val());
        formData.append('enTitle', enTitle);
        formData.append('privacy', privacy);
        formData.append('content', content);
        formData.append('coverImage', coverImageUrl);

        // 如果是编辑模式，添加ID
        if (currentEditingId) {
            formData.append('id', currentEditingId);
        }

        // 设置加载状态
        const $submitBtn = $(this).find('[type="submit"]');
        const originalHtml = $submitBtn.html();
        $submitBtn.html('<i class="fas fa-spinner fa-spin"></i> 发布中...').prop('disabled', true);

        // 发送请求
        const url = currentEditingId ? '/api/article/update' : '/api/article/add';

        $.ajax({
            url: url,
            type: 'POST',
            processData: false,
            contentType: false,
            data: formData,
            success: function (data) {
                if (data.status === 0) {
                    showAlert(currentEditingId ? '博客已成功更新！' : '博客已成功发布！', 'success');
                    closeOverlayFunc();
                    // 如果当前在博客管理页面，刷新列表
                    if (document.getElementById('blog-management').classList.contains('active')) {
                        fetchAndRenderBlogPosts();
                    }
                } else {
                    showAlert('操作失败：' + (data.message || '未知错误'), 'error');
                }
            },
            error: function (xhr, status, error) {
                console.error('操作失败:', error);
                showAlert('操作失败：' + (xhr.responseJSON?.message || error), 'error');
            },
            complete: function () {
                $submitBtn.html(originalHtml).prop('disabled', false);
            }
        });
    });

    // 保存草稿
    $('#save-draft').click(function () {
        const title = $('#blog-title').val();
        const tag = $('#blog-category').val();
        const content = editor ? editor.getMarkdown() : '';

        if (!title.trim() && !content.trim()) {
            showAlert('请输入标题或内容再保存草稿', 'warning');
            return;
        }

        // 收集草稿数据
        const formData = new FormData();
        formData.append('title', title || '无标题草稿');
        formData.append('tag', tag || '未分类');
        formData.append('subtitle', $('#blog-subtitle').val());
        formData.append('enTitle', $('#blog-en-title').val());
        formData.append('privacy', $('input[name="privacy"]:checked').val());
        formData.append('content', content);
        formData.append('coverImage', coverImageUrl);
        formData.append('status', 'draft');

        if (currentEditingId) {
            formData.append('id', currentEditingId);
        }

        // 设置按钮状态
        const $btn = $(this);
        const originalHtml = $btn.html();
        $btn.html('<i class="fas fa-spinner fa-spin"></i> 保存中...').prop('disabled', true);

        // 发送保存请求
        const url = currentEditingId ? '/api/article/update' : '/api/article/add';

        $.ajax({
            url: url,
            type: 'POST',
            processData: false,
            contentType: false,
            data: formData,
            success: function (data) {
                if (data.status === 0) {
                    showAlert('草稿保存成功！', 'success');
                    closeOverlayFunc();
                    // 如果当前在博客管理页面，刷新列表
                    if (document.getElementById('blog-management').classList.contains('active')) {
                        fetchAndRenderBlogPosts();
                    }
                } else {
                    showAlert('保存草稿失败：' + (data.message || '未知错误'), 'error');
                }
            },
            error: function (xhr, status, error) {
                console.error('保存草稿失败:', error);
                showAlert('保存草稿失败：' + (xhr.responseJSON?.message || error), 'error');
            },
            complete: function () {
                $btn.html(originalHtml).prop('disabled', false);
            }
        });
    });

    // 显示通知
    function showAlert(message, type = 'success') {
        const alertDiv = document.createElement('div');
        alertDiv.className = `alert alert-${type}`;

        const typeStyles = {
            success: {background: '#06d6a0', color: 'white', icon: '✓'},
            error: {background: '#ff6b6b', color: 'white', icon: '✗'},
            warning: {background: '#ffd166', color: '#333', icon: '⚠'},
            info: {background: '#118ab2', color: 'white', icon: 'ℹ'}
        };

        const style = typeStyles[type] || typeStyles.success;
        alertDiv.style.background = style.background;
        alertDiv.style.color = style.color;

        alertDiv.innerHTML = `
            <span class="alert-icon">${style.icon}</span>
            <span class="alert-message">${message}</span>
            <button class="alert-close">&times;</button>
        `;

        document.body.appendChild(alertDiv);

        // 关闭按钮事件
        const closeBtn = alertDiv.querySelector('.alert-close');
        closeBtn.addEventListener('click', function () {
            alertDiv.style.animation = 'slideOut 0.3s ease-in';
            setTimeout(() => alertDiv.remove(), 300);
        });

        // 自动关闭
        setTimeout(() => {
            if (alertDiv.parentNode) {
                alertDiv.style.animation = 'slideOut 0.3s ease-in';
                setTimeout(() => alertDiv.remove(), 300);
            }
        }, 3000);
    }

    // 获取并渲染博客列表
    function fetchAndRenderBlogPosts() {
        blogTableBody.innerHTML = '<tr><td colspan="7" class="loading-indicator"><i class="fas fa-spinner fa-spin"></i> 正在加载博客文章...</td></tr>';

        $.ajax({
            url: '/api/article/posts',
            method: 'GET',
            dataType: 'json',
            success: function (response) {
                if (response.status === 0 && response.data && response.data.length > 0) {
                    renderBlogTable(response.data);
                    // 更新仪表盘的文章总数
                    updateArticleCount(response.data.length);
                } else {
                    blogTableBody.innerHTML = '<tr><td colspan="7" class="no-results"><i class="fas fa-exclamation-circle"></i> 暂无博客文章</td></tr>';
                    updateArticleCount(0);
                }
            },
            error: function (xhr, status, error) {
                blogTableBody.innerHTML = '<tr><td colspan="7" class="error-message"><i class="fas fa-exclamation-triangle"></i> 加载失败，请刷新重试</td></tr>';
                console.error('获取博客文章失败:', error);
            }
        });
    }

    // 更新仪表盘的文章总数
    function updateArticleCount(count) {
        const totalArticlesElement = document.getElementById('total-articles');
        if (totalArticlesElement) {
            totalArticlesElement.textContent = count;
        }
    }

    // 渲染博客表格
    function renderBlogTable(posts) {
        blogTableBody.innerHTML = '';

        posts.forEach(post => {
            const statusClass = post.status === 0 ? 'status-published' : 'status-draft';
            const statusText = post.status === 0 ? '已发布' : '草稿';

            blogTableBody.innerHTML += `
                <tr>
                    <td>${post.id}</td>
                    <td>${post.title || '无标题'}</td>
                    <td>${post.tag || '未分类'}</td>
                    <td>${post.author || '未知作者'}</td>
                    <td><span class="status ${statusClass}">${statusText}</span></td>
                    <td>${post.createTime || ''}</td>
                    <td>${post.readCount}</td>
                    <td class="action-btns">
                        <div class="action-btn edit" data-id="${post.id}"><i class="fas fa-edit"></i></div>
                        <div class="action-btn delete" data-id="${post.id}"><i class="fas fa-trash"></i></div>
                    </td>
                </tr>
            `;
        });

        // 绑定操作按钮事件
        bindActionButtons();
    }

    // 绑定操作按钮事件
    function bindActionButtons() {
        $('.action-btn.edit').click(function () {
            const postId = $(this).data('id');
            editBlogPost(postId);
        });

        $('.action-btn.delete').click(function () {
            const postId = $(this).data('id');
            deleteBlogPost(postId);
        });
    }

    // 编辑博客
    function editBlogPost(postId) {
        $.ajax({
            url: `/api/article/get/${postId}`,
            method: 'GET',
            dataType: 'json',
            beforeSend: function () {
                showAlert('正在加载文章...', 'info');
            },
            success: function (response) {
                if (response.status === 0 && response.data) {
                    const post = response.data;
                    currentEditingId = post.id;

                    // 打开浮层
                    overlay.style.display = 'block';
                    document.body.style.overflow = 'hidden';
                    overlayTitle.textContent = '编辑博客';

                    // 延迟初始化编辑器并填充数据
                    setTimeout(function () {
                        try {
                            initEditor(post.content);

                            // 填充表单数据
                            $('#blog-title').val(post.title);
                            $('#blog-subtitle').val(post.subtitle || '');
                            $('#blog-en-title').val(post.enTitle || '');
                            $('#blog-category').val(post.tag || '');
                            $(`input[name="privacy"][value="${post.privacy || 'public'}"]`).prop('checked', true);

                            // 设置封面图
                            if (post.coverImage) {
                                coverImageUrl = post.coverImage;
                                coverPreview.src = post.coverImage;
                                coverPreview.style.display = 'block';
                                coverUpload.querySelector('p').textContent = '更换封面图';
                            }

                        } catch (e) {
                            console.error('编辑器初始化失败:', e);
                            setTimeout(() => {
                                initEditor(post.content);
                                // 重新填充数据
                                $('#blog-title').val(post.title);
                                $('#blog-subtitle').val(post.subtitle || '');
                                $('#blog-en-title').val(post.enTitle || '');
                                $('#blog-category').val(post.tag || '');
                                $(`input[name="privacy"][value="${post.privacy || 'public'}"]`).prop('checked', true);
                            }, 200);
                        }
                    }, 150);
                } else {
                    showAlert('加载文章失败：' + (response.message || '未知错误'), 'error');
                }
            },
            error: function (xhr, status, error) {
                showAlert('加载文章失败：' + (xhr.responseJSON?.message || error), 'error');
            }
        });
    }

    // 删除博客
    function deleteBlogPost(postId) {
        if (confirm('确定要删除这篇文章吗？此操作不可撤销！')) {
            $.ajax({
                url: `/api/article/delete/${postId}`,
                method: 'DELETE',
                dataType: 'json',
                beforeSend: function () {
                    const $btn = $(`[data-id="${postId}"]`).closest('tr');
                    $btn.css('opacity', '0.5').css('pointer-events', 'none');
                },
                success: function (response) {
                    if (response.status === 0) {
                        showAlert('文章删除成功！', 'success');
                        fetchAndRenderBlogPosts();
                    } else {
                        showAlert('删除失败: ' + (response.message || '未知错误'), 'error');
                    }
                },
                error: function (xhr, status, error) {
                    showAlert('删除失败: ' + (xhr.responseJSON?.message || error), 'error');
                }
            });
        }
    }

    // 获取并渲染芯片对比记录
    function fetchAndRenderChipCompareRecords() {
        chipCompareTableBody.innerHTML = '<tr><td colspan="12" class="loading-indicator"><i class="fas fa-spinner fa-spin"></i> 正在加载芯片对比记录...</td></tr>';

        $.ajax({
            url: '/api/chip/compare/records',
            method: 'GET',
            data: {pageNum: chipCompareCurrentPage, pageSize: chipComparePageSize},
            dataType: 'json',
            success: function (response) {
                if (response.status === 0 && response.data && response.data.length > 0) {
                    // 更新分页信息
                    chipCompareTotalRecords = response.total;
                    chipCompareTotalPages = Math.ceil(chipCompareTotalRecords / chipComparePageSize);
                    updateChipComparePagination();

                    // 渲染表格
                    renderChipCompareTable(response.data);
                } else {
                    chipCompareTableBody.innerHTML = '<tr><td colspan="12" class="no-results"><i class="fas fa-exclamation-circle"></i> 暂无芯片对比记录</td></tr>';
                    chipCompareTotalRecords = 0;
                    chipCompareTotalPages = 1;
                    updateChipComparePagination();
                }
            },
            error: function (xhr, status, error) {
                chipCompareTableBody.innerHTML = '<tr><td colspan="12" class="error-message"><i class="fas fa-exclamation-triangle"></i> 加载失败，请刷新重试</td></tr>';
                console.error('获取芯片对比记录失败:', error);
            }
        });
    }

    // 渲染芯片对比记录表格
    function renderChipCompareTable(records) {
        chipCompareTableBody.innerHTML = '';

        records.forEach(record => {
            const statusClass = record.status === 0 ? 'status-published' : 'status-draft';
            const statusText = record.status === 0 ? '成功' : '失败';

            chipCompareTableBody.innerHTML += `
            <tr>
                <td>${record.id}</td>
                <td>${record.userId || '未知'}</td>
                <td>${record.firstChipPartNumber || '未知'}</td>
                <td>${record.secondChipPartNumber || '未知'}</td>
                <td><span class="status ${statusClass}">${statusText}</span></td>
                <td>${record.model || '未知'}</td>
                <td>${record.inputTokens || 0}</td>
                <td>${record.outputTokens || 0}</td>
                <td>${record.duration || 0}</td>
                <td>${record.cost || 0}</td>
                <td>${record.createTime || '未知日期'}</td>
                <td class="action-btns">
                    <div class="action-btn view" data-id="${record.id}"><i class="fas fa-eye"></i></div>
                    <div class="action-btn delete" data-id="${record.id}"><i class="fas fa-trash"></i></div>
                </td>
            </tr>
        `;
        });

        // 绑定操作按钮事件
        bindChipCompareActionButtons();
    }

    // 绑定芯片对比记录操作按钮事件
    function bindChipCompareActionButtons() {
        $('.action-btn.view').click(function () {
            const recordId = $(this).data('id');
            viewChipCompareRecord(recordId);
        });

        $('.action-btn.delete').click(function () {
            const recordId = $(this).data('id');
            deleteChipCompareRecord(recordId);
        });
    }

    // 查看芯片对比记录详情
    function viewChipCompareRecord(recordId) {
        // 这里可以实现查看记录详情的功能
        window.open(`/api/chip/compare/result?id=${recordId}&type=md`, '_blank');
    }

    // 绑定芯片对比记录分页按钮事件
    chipComparePrevBtn.addEventListener('click', function () {
        if (chipCompareCurrentPage > 1) {
            chipCompareCurrentPage--;
            fetchAndRenderChipCompareRecords();
        }
    });

    chipCompareNextBtn.addEventListener('click', function () {
        if (chipCompareCurrentPage < chipCompareTotalPages) {
            chipCompareCurrentPage++;
            fetchAndRenderChipCompareRecords();
        }
    });


    // 页面加载完成后，初始化仪表盘数据
    function initDashboardData() {
        // 获取文章总数 - 使用新的count接口
        $.ajax({
            url: '/api/article/count',
            method: 'GET',
            dataType: 'json',
            success: function (response) {
                if (response.status === 0 && response.data !== undefined) {
                    updateArticleCount(response.data);
                }
            },
            error: function (xhr, status, error) {
                console.error('获取文章总数失败:', error);
            }
        });
    }

    // 初始化仪表盘数据
    initDashboardData();
});