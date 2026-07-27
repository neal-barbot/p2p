$(document).ready(function () {
    marked.setOptions({
        table: true,
        gfm: true,
        breaks: true,
        highlight: function (code, lang) {
            const validLanguage = hljs.getLanguage(lang) ? lang : 'plaintext';
            return hljs.highlight(code, {language: validLanguage}).value;
        },
    });
});

const editor = editormd("content-editor", {
    width: "95%",
    height: "700",
    path: "/static/lib/",
    markdown: "",
    saveHTMLToTextarea: true,
    codeFold: true,
    taskList: true,
    emoji: true,
    tocm: true,
    tex: true,
    flowChart: true,
    sequenceDiagram: true,
    imageUpload: true,
    tocDropdown: true,
    imageFormats: ["jpg", "jpeg", "gif", "png", "bmp", "webp"],
    imageUploadURL: "/api/editormd/album",
    htmlDecode: false,
    onload: function () {
        initPasteDragImg(this);
    }
});

function initPasteDragImg(Editor) {
    const doc = document.getElementById(Editor.id);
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
        } else {
            console.log("当前浏览器不支持");
            return;
        }
        if (!file) {
            console.log("粘贴内容非图片");
            return;
        }
        uploadImg(file, Editor);
    });

    const dashboard = document.getElementById(Editor.id);
    dashboard.addEventListener("dragover", function (e) {
        e.preventDefault()
        e.stopPropagation()
    })
    dashboard.addEventListener("dragenter", function (e) {
        e.preventDefault()
        e.stopPropagation()
    })
    dashboard.addEventListener("drop", function (e) {
        e.preventDefault()
        e.stopPropagation()
        var files = this.files || e.dataTransfer.files;
        uploadImg(files[0], Editor);
    })
}

function uploadImg(file, Editor) {
    const formData = new FormData();
    if (file === undefined) {
        alert("不支持的文件类型!");
        return;
    }
    const fileName = file.name;
    if (/\.(png|jpg|jpeg|gif|bmp|ico|webp)$/.test(fileName)) {
    } else {
        alert("不支持的文件类型!");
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
            if (d.success === 1) {
                const url = d.url;
                if (/\.(png|jpg|jpeg|gif|bmp|ico|webp)$/.test(url)) {
                    Editor.insertValue("![image](" + url + ")");
                } else {
                    Editor.insertValue("[下载附件](" + url + ")");
                }
            } else {
                alert(d.message);
            }
        }
    });
}

// Tab 点击事件
$(".tab-header").on("click", ".tab-item", function () {
    const tabId = $(this).data("tab");
    $(".tab-item").removeClass("active");
    $(this).addClass("active");
    $(".tab-pane").removeClass("active");
    $(`#${tabId}-panel`).addClass("active");

    if (tabId === "recent") {
        getChipHighlightRecords();
    }
});

function getChipHighlightRecords() {
    const recentPanel = $('#recent-panel');
    $.ajax({
        url: '/api/chip/highlight/records',
        method: 'GET',
        success: function (response) {
            console.log('最近卖点提炼记录:', response);
            if (response.status !== 0) {
                console.error("get chip highlight records error.", response);
                return;
            }
            const records = response.data;
            let table = '<table border="1" style="width: 100%; border-collapse: collapse;">';
            table += `
                    <thead>
                        <tr>
                            <th style="text-align: left; padding: 8px;">序号</th>
                            <th style="text-align: left; padding: 8px;">芯片型号</th>
                            <th style="text-align: left; padding: 8px;">状态</th>
                            <th style="text-align: left; padding: 8px;">AI模型</th>
                            <th style="text-align: left; padding: 8px;">Input_tokens</th>
                            <th style="text-align: left; padding: 8px;">Output_tokens</th>
                            <th style="text-align: left; padding: 8px;">耗时(毫秒)</th>
                            <th style="text-align: left; padding: 8px;">消耗成本(元)</th>
                            <th style="text-align: left; padding: 8px;">时间</th>
                            <th style="text-align: left; padding: 8px;">文件下载</th>
                        </tr>
                    </thead>
                    <tbody>
                `;
            records.forEach((record, index) => {
                table += `
                        <tr>
                            <td style="padding: 8px;">${index + 1}</td>
                            <td style="padding: 8px;">${record.chipPartNumber}</td>
                            <td style="padding: 8px;">${record.status === 0 ? "成功" : "失败"}</td>
                            <td style="padding: 8px;">${record.model}</td>
                            <td style="padding: 8px;">${record.inputTokens}</td>
                            <td style="padding: 8px;">${record.outputTokens}</td>
                            <td style="padding: 8px;">${record.duration}</td>
                            <td style="padding: 8px;">${record.cost}</td>
                            <td style="padding: 8px;">${record.createTime || '未知日期'}</td>
                            <td style="padding: 8px;">${record.status !== 0 ? '' : `<a href="/api/chip/highlight/result?id=${record.id}">下载md</a>`}</td>
                        </tr>
                    `;
            });
            table += '</tbody></table>';
            recentPanel.empty();
            recentPanel.append(table);
        },
        error: function (xhr, status, error) {
            console.error('Get chip highlight records error.', error);
            recentPanel.innerHTML = "获取记录失败:" + error;
        }
    });
}

const $analyzeButton = $(".analyze-btn");
let fileCount = 0;

// 文件上传逻辑
$('#file-upload').change(function (e) {
    const files = e.target.files;
    let uploadFiles = [...files];
    fileCount = $(".file-list li").length;

    uploadFiles.forEach((file, index) => {
        const formData = new FormData();
        formData.append("file", file);
        if (fileCount >= 1) {
            alert("每次只能上传一个文件！");
            return;
        }

        $.ajax({
            url: "/api/chip/pdf/upload",
            type: "POST",
            data: formData,
            processData: false,
            contentType: false,
            success: function (data) {
                if (data.status !== 0) {
                    alert("上传失败");
                    return;
                }
                fileCount++;
                const chipPartNumber = file.name.replace(/\.[^/.]+$/, '');
                $('.file-list').append(`
                            <li>
                                <div style="display: none">${file.name}</div>
                                ${file.name} (${(file.size / 1024 / 1024).toFixed(2)} MB)
                                &emsp;芯片型号：<input type="text" value="${chipPartNumber}" placeholder="请输入芯片型号">
                                <button class="remove-file">❌</button>
                            </li>
                        `);
                updateAnalyzeButton();
            },
            error: function () {
                alert("文件上传失败，请重试！");
            },
        });
    });
});

// 移除文件
$('.file-list').on('click', '.remove-file', function () {
    fileCount--;
    $(this).closest('li').remove();
    updateAnalyzeButton();
});

// 更新分析按钮状态
function updateAnalyzeButton() {
    if (fileCount > 0) {
        $analyzeButton.prop("disabled", false);
    } else {
        $analyzeButton.prop("disabled", true);
    }
}

const analyzeButton = $('.analyze-btn');
const buttonText = $('.button-text');
const loadingIcon = $('.fa-spinner');

// 分析按钮点击逻辑
analyzeButton.click(function () {
    const stream = !!$('#streaming-checkbox').prop('checked');
    console.log("stream:", stream);
    buttonText.text('Loading...');
    loadingIcon.show();
    analyzeButton.prop('disabled', true);

    if (stream === true) {
        analyzeWithStream();
    } else {
        analyze()
    }
});

// 分析（流式）
function analyzeWithStream() {
    if (fileCount === 0) return;

    const fileList = $('.file-list li').map(function () {
        return $(this).find('div').text();
    }).get();

    const chipPartNumberList = $('.file-list li').map(function () {
        return $(this).find('input').val();
    }).get();

    const progressBar = $('.progress-bar .progress');
    const reportPanel = $('#report-panel');
    progressBar.width('0%');
    reportPanel.empty();
    reportPanel.html(`
                <div class="info-box">
                    <div id="streaming-content">
                        <h3>🔍 正在提炼卖点中...</h3>
                    </div>
                </div>
            `);

    const modelName = $('#apiModelDropdown').val();
    const userPrompt = $('#prompt-text').val();
    const temperature = $('#temperature').val();
    const maxTokens = $('#max-tokens').val();
    console.log("modelName:", modelName);
    console.log("userPrompt:", userPrompt);
    console.log("temperature:", temperature);
    console.log("maxTokens:", maxTokens);

    const streamingContent = $('#streaming-content');
    let fullResponse = '';

    fetch('/api/chip/highlight/stream', {
        method: 'POST',
        headers: {
            'Content-Type': 'application/json',
        },
        body: JSON.stringify({
            fileList: fileList,
            chipPartNumberList: chipPartNumberList,
            stream: true,
            userPrompt: userPrompt,
            temperature: temperature,
            maxTokens: maxTokens,
            modelName: modelName,
        }),
    }).then(response => {
        if (!response.ok) {
            throw new Error('请求失败');
        }
        const reader = response.body.getReader();
        const decoder = new TextDecoder("utf-8");

        function readStream() {
            return reader.read().then(({done, value}) => {
                if (done) {
                    fullResponse = fullResponse.replace(/```markdown\s*([\s\S]*?)\s*```/gm, '$1').trim();
                    console.log("fullResponse:", fullResponse);

                    editor.setMarkdown(fullResponse);
                    streamingContent.html(marked(fullResponse));
                    streamingContent.find('pre code').each((i, block) => {
                        hljs.highlightElement(block);
                    });

                    streamingContent.append('<p><strong>✅ 卖点提炼完成</strong></p>');
                    progressBar.width('100%');
                    buttonText.text('🔍 开始提炼');
                    loadingIcon.hide();
                    analyzeButton.prop('disabled', false);
                    return;
                }
                let s = decoder.decode(value, {stream: true});
                console.log("chunk:", s);
                const lines = s.split("\n");

                for (let line of lines) {
                    if (line.startsWith("data:")) {
                        line = line.substring(5).trim();
                    }
                    if (!line) {
                        continue;
                    }
                    try {
                        const parsedChunk = JSON.parse(line);
                        const type = parsedChunk?.type;
                        if (type === "message") {
                            const content = parsedChunk?.content;
                            if (content) {
                                fullResponse += content;
                                streamingContent.html(marked(fullResponse));
                                streamingContent.find('pre code').each((i, block) => {
                                    hljs.highlightElement(block);
                                });
                                streamingContent.scrollTop(streamingContent[0].scrollHeight);
                            }
                        } else if (type === "progress") {
                            const progress = parsedChunk?.progress;
                            if (progress !== undefined) {
                                progressBar.width(progress + '%');
                            }
                        }
                    } catch (e) {
                        console.log("解析JSON失败:", e);
                    }
                }
                return readStream();
            });
        }
        return readStream();
    }).catch(error => {
        console.error('Error:', error);
        reportPanel.html(`
                <div class="error-box">
                    <h3>❌ 卖点提炼失败</h3>
                    <p>${error.message}</p>
                </div>
            `);
        buttonText.text('🔍 开始提炼');
        loadingIcon.hide();
        analyzeButton.prop('disabled', false);
    });
}

// 分析（非流式）
function analyze() {
    if (fileCount === 0) return;

    const fileList = $('.file-list li').map(function () {
        return $(this).find('div').text();
    }).get();

    const chipPartNumberList = $('.file-list li').map(function () {
        return $(this).find('input').val();
    }).get();

    const modelName = $('#apiModelDropdown').val();
    const userPrompt = $('#prompt-text').val();
    const temperature = $('#temperature').val();
    const maxTokens = $('#max-tokens').val();

    const progressBar = $('.progress-bar .progress');
    const reportPanel = $('#report-panel');
    progressBar.width('0%');
    reportPanel.empty();
    reportPanel.html(`
                <div class="info-box">
                    <h3>🔍 正在提炼卖点中...</h3>
                </div>
            `);

    $.ajax({
        url: '/api/chip/highlight',
        method: 'POST',
        contentType: 'application/json',
        data: JSON.stringify({
            fileList: fileList,
            chipPartNumberList: chipPartNumberList,
            userPrompt: userPrompt,
            temperature: temperature,
            maxTokens: maxTokens,
            modelName: modelName,
        }),
        success: function (response) {
            if (response.status !== 0) {
                reportPanel.html(`
                        <div class="error-box">
                            <h3>❌ 卖点提炼失败</h3>
                            <p>${response.message}</p>
                        </div>
                    `);
                return;
            }

            const result = response.data;
            editor.setMarkdown(result);
            reportPanel.html(marked(result));
            reportPanel.find('pre code').each((i, block) => {
                hljs.highlightElement(block);
            });

            progressBar.width('100%');
            buttonText.text('🔍 开始提炼');
            loadingIcon.hide();
            analyzeButton.prop('disabled', false);
        },
        error: function (xhr, status, error) {
            console.error('Error:', error);
            reportPanel.html(`
                    <div class="error-box">
                        <h3>❌ 卖点提炼失败</h3>
                        <p>${error}</p>
                    </div>
                `);
            buttonText.text('🔍 开始提炼');
            loadingIcon.hide();
            analyzeButton.prop('disabled', false);
        }
    });
}