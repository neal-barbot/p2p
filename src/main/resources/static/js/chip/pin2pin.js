/* Pin2Pin Notebook: Sources | Chat | Studio */
const MIN_CHIP_COUNT = 2;
const MAX_CHIP_COUNT = 10;
const UPLOAD_TIMEOUT_MS = 120000;
const MD_THROTTLE_MS = 120;

let qaSessionId = null;
let qaBusy = false;
let compareBusy = false;
let uploadSeq = 0;
let reportGenerated = false;

const PURIFY_OPTS = {
    ADD_TAGS: ['table', 'thead', 'tbody', 'tfoot', 'tr', 'th', 'td', 'h1', 'h2', 'h3', 'h4', 'pre', 'code', 'ul', 'ol', 'li', 'p', 'br', 'strong', 'em', 'a', 'blockquote', 'hr', 'span'],
    ADD_ATTR: ['href', 'target', 'rel', 'class', 'colspan', 'rowspan']
};

// 与后端 fillDefaultParams / chip.compare.pi.default-model 保持一致
const DEFAULT_MODEL = 'deepseek-v4-flash';

$(document).ready(function () {
    initMarked();
    initUpload();
    initChat();
    initStudio();
    refreshQuota();
    loadHistory();
    updateSourceCount();
});

function initMarked() {
    if (typeof marked === 'undefined') return;
    if (typeof marked.setOptions === 'function') {
        marked.setOptions({gfm: true, breaks: true, pedantic: false});
    } else if (typeof marked.use === 'function') {
        marked.use({gfm: true, breaks: true, pedantic: false});
    }
}

function normalizeMarkdown(text) {
    if (!text) return '';
    let s = String(text).replace(/\r\n/g, '\n').replace(/\r/g, '\n');
    // 部分模型会把强调符转义输出；先还原，再交给 Markdown 解析器。
    s = s.replace(/\\([*_])/g, '$1');
    // CommonMark 的强调符不能在 ** 的内侧留空格。模型常输出 ** 参数名** 或
    // ** 参数名 **，marked 会按规范将其作为普通文本；这里保留强调语义并收紧空格。
    // 限制在单行，避免把未闭合的流式内容或相邻段落错误配对。
    s = s.replace(/\*\*[ \t]*([^*\n]+?)[ \t]*\*\*/g, '**$1**');
    // 行首 ###标题 -> ### 标题（第三个字符不能是 #，避免拆散 ###）
    s = s.replace(/(^|\n)(#{1,6})([^#\s\n])/g, '$1$2 $3');
    // 正文后紧跟标题（如前句。### 第四步；前字符排除字母数字，避免误伤 C# / F#）
    s = s.replace(/([^\n#A-Za-z0-9])(#{1,6} )/g, '$1\n\n$2');
    // 标题与表格粘在同一行
    s = s.replace(/(^|\n)(#{1,6} [^\n|]+)\|/g, '$1$2\n|');
    // 非表格行（行首不是 |）中间粘了多列表格
    s = s.replace(/^([^|\n][^|\n]*)\|([^\n]*\|[^\n]*\|.*)$/gm, '$1\n|$2');
    // 正文后紧跟无空格标题（如 报告##1.产品定义；用 #{2,6} 避免误伤 C#）
    s = s.replace(/([^\n#\s])(#{2,6})(?=[^\s#])/g, '$1\n\n$2 ');
    // 标题行内多余的 # 章节号（如 ## #1.产品定义 -> ## 1.产品定义）
    s = s.replace(/(^|\n)(#{1,6}[ \t]+)#+[ \t]*/g, '$1$2');
    // CommonMark flanking：闭合 ** 紧跟在 CJK 标点后、后面又直接接中文/字母时不是 right-flanking，
    // marked 会把 ** 当字面量留下（如 「……」。**请根据）。闭合后补空格即可识别。
    s = s.replace(/\*\*([^*]+?)\*\*(?=[\u4e00-\u9fffA-Za-z0-9])/g, '**$1** ');
    return s;
}

function renderMarkdown(text, streaming) {
    let normalized = normalizeMarkdown(text || '');
    // 流式 token 可能正好停在一个 ** 的中间；临时补齐闭合符，避免把 Markdown 标记显示给用户。
    if (streaming) {
        const emphasisCount = (normalized.match(/\*\*/g) || []).length;
        if (emphasisCount % 2 === 1) normalized = normalizeMarkdown(normalized + '**');
    }
    if (typeof marked === 'undefined') {
        return $('<div>').text(normalized).html().replace(/\n/g, '<br>');
    }
    const html = typeof marked.parse === 'function' ? marked.parse(normalized) : marked(normalized);
    if (typeof DOMPurify !== 'undefined') {
        return DOMPurify.sanitize(html, PURIFY_OPTS);
    }
    return html;
}

// KaTeX 渲染：PDF Markdown 中的电气参数可能带 LaTeX（$\mathrm{V}_{CC}$、\times 等），
// 不渲染时用户看到的是原始公式源码。KaTeX 用 defer 加载，未就绪时静默跳过（下次渲染会补上）。
const MATH_DELIMITERS = [
    {left: '$$', right: '$$', display: true},
    {left: '\\[', right: '\\]', display: true},
    {left: '$', right: '$', display: false},
    {left: '\\(', right: '\\)', display: false}
];

function renderMathIn(el) {
    if (!el || typeof renderMathInElement !== 'function') return;
    try {
        renderMathInElement(el, {
            delimiters: MATH_DELIMITERS,
            throwOnError: false,
            // 表格里的 $ 常是货币/占位符，errorColor 保持正文色避免满屏红字
            errorColor: 'inherit',
            ignoredTags: ['script', 'noscript', 'style', 'textarea', 'pre', 'code']
        });
    } catch (e) { /* 渲染失败保留原文，不影响报告可读性 */ }
}

// 统一入口：写入 Markdown 并补渲染数学公式
function setMarkdownHtml(el, text) {
    if (!el) return;
    el.innerHTML = renderMarkdown(text || '');
    renderMathIn(el);
}

// 结构化报告协议：Markdown 只用于叙述块；关键对比表格由 headers/rows 渲染成真实 DOM。
// 单元格一律走 textContent，避免模型输出的 HTML、未闭合星号或错位管道影响报告结构。
function normalizeReportCell(value) {
    return String(value == null ? '' : value)
        .replace(/\*\*[ \t]*([^*\n]+?)[ \t]*\*\*/g, '$1')
        .replace(/`([^`]*)`/g, '$1')
        .replace(/\s+/g, ' ')
        .trim();
}

function renderStructuredReport(el, model) {
    if (!el || !model || !Array.isArray(model.blocks)) return false;
    const fragment = document.createDocumentFragment();
    model.blocks.forEach(function (block) {
        if (!block || block.type === 'markdown') {
            const section = document.createElement('section');
            section.className = 'report-markdown-block markdown-body';
            setMarkdownHtml(section, block && block.markdown ? block.markdown : '');
            fragment.appendChild(section);
            return;
        }
        if (block.type !== 'table' || !Array.isArray(block.headers)) return;
        const shell = document.createElement('section');
        shell.className = 'report-table-block';
        const scroll = document.createElement('div');
        scroll.className = 'report-table-scroll';
        const table = document.createElement('table');
        table.className = 'report-data-table';
        const thead = document.createElement('thead');
        const headerRow = document.createElement('tr');
        block.headers.forEach(function (header) {
            const th = document.createElement('th');
            th.textContent = normalizeReportCell(header);
            headerRow.appendChild(th);
        });
        thead.appendChild(headerRow);
        table.appendChild(thead);
        const tbody = document.createElement('tbody');
        (Array.isArray(block.rows) ? block.rows : []).forEach(function (row) {
            const tr = document.createElement('tr');
            const cells = Array.isArray(row) ? row : [];
            block.headers.forEach(function (_, index) {
                const td = document.createElement('td');
                td.textContent = normalizeReportCell(cells[index]);
                if (index === 0) td.className = 'report-key-cell';
                tr.appendChild(td);
            });
            tbody.appendChild(tr);
        });
        table.appendChild(tbody);
        scroll.appendChild(table);
        shell.appendChild(scroll);
        fragment.appendChild(shell);
    });
    el.replaceChildren(fragment);
    renderMathIn(el);
    return true;
}

// 把 Markdown 还原为纯文本，用于摘要等不支持渲染的场景
function markdownToPlainText(md) {
    if (!md) return '';
    let s = normalizeMarkdown(String(md));
    s = s.replace(/```[\s\S]*?```/g, ' ');
    s = s.replace(/`([^`]*)`/g, '$1');
    s = s.replace(/^\s*\|.*\|\s*$/gm, function (line) {
        if (/^\s*\|[\s:|-]+\|\s*$/.test(line)) return ' ';
        return line.replace(/\|/g, ' ');
    });
    s = s.replace(/^\s{0,3}#{1,6}\s*/gm, '');
    s = s.replace(/!\[([^\]]*)\]\([^)]*\)/g, '$1');
    s = s.replace(/\[([^\]]*)\]\([^)]*\)/g, '$1');
    s = s.replace(/(\*\*|__)([\s\S]*?)\1/g, '$2');
    s = s.replace(/(\*|_)([^*_]+)\1/g, '$2');
    s = s.replace(/^\s*[-*+]\s+/gm, '');
    s = s.replace(/^\s*\d+\.\s+/gm, '');
    s = s.replace(/^\s*>\s?/gm, '');
    s = s.replace(/^\s*(-{3,}|\*{3,}|_{3,})\s*$/gm, ' ');
    return s.replace(/[ \t]+/g, ' ').replace(/\n{3,}/g, '\n\n').trim();
}

function createThrottledRenderer(el, intervalMs) {
    let pending = '';
    let timer = null;
    return {
        update(text) {
            pending = text;
            if (timer) return;
            timer = setTimeout(() => {
                timer = null;
                if (el) el.innerHTML = renderMarkdown(pending, true);
            }, intervalMs || MD_THROTTLE_MS);
        },
        flush(text) {
            if (timer) {
                clearTimeout(timer);
                timer = null;
            }
            pending = text;
            // 只在 flush（内容已完整）时跑 KaTeX：流式中途 $ 常是半个公式，渲染会抖动
            setMarkdownHtml(el, pending);
        }
    };
}

async function readSseJsonStream(response, onEvent) {
    const reader = response.body.getReader();
    const decoder = new TextDecoder('utf-8');
    let buffer = '';
    while (true) {
        const {done, value} = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, {stream: true});
        const lines = buffer.split('\n');
        buffer = lines.pop() || '';
        for (const line of lines) {
            if (!line.startsWith('data:')) continue;
            const raw = line.slice(5).trim();
            if (!raw || raw === '[DONE]') continue;
            let obj;
            try {
                obj = JSON.parse(raw);
            } catch (e) {
                continue;
            }
            onEvent(obj);
        }
    }
    if (buffer.startsWith('data:')) {
        try {
            onEvent(JSON.parse(buffer.slice(5).trim()));
        } catch (e) { /* ignore */ }
    }
}

function escapeHtml(s) {
    return $('<div>').text(s == null ? '' : String(s)).html();
}

// 在消息气泡内追加错误条，不覆盖已渲染的内容
function appendErrorBanner(contentEl, text) {
    if (!contentEl) return;
    const banner = document.createElement('div');
    banner.className = 'error-banner';
    banner.style.cssText = 'margin-top:8px;padding:8px 12px;border-radius:8px;background:#fdecea;color:#b3261e;font-size:13px;';
    banner.textContent = text;
    contentEl.appendChild(banner);
}

// 复制文本到剪贴板，优先 navigator.clipboard，失败回退 execCommand
async function copyTextToClipboard(text) {
    if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
        try {
            await navigator.clipboard.writeText(text);
            return true;
        } catch (e) { /* fall through */ }
    }
    try {
        const ta = document.createElement('textarea');
        ta.value = text;
        ta.style.position = 'fixed';
        ta.style.opacity = '0';
        document.body.appendChild(ta);
        ta.select();
        const ok = document.execCommand('copy');
        document.body.removeChild(ta);
        return ok;
    } catch (e) {
        return false;
    }
}

// 在 AI 消息气泡底部追加操作栏：复制 Markdown / 赞 / 踩
// getRawText/getMessageId 均为取值函数，messageId 为 null 时只显示复制按钮
function attachMessageActions(contentEl, getRawText, getMessageId) {
    if (!contentEl || contentEl.querySelector('.msg-actions')) return;
    const bar = document.createElement('div');
    bar.className = 'msg-actions';

    const copyBtn = document.createElement('button');
    copyBtn.type = 'button';
    copyBtn.className = 'msg-action-btn msg-copy-btn';
    copyBtn.textContent = '复制 Markdown';
    copyBtn.addEventListener('click', async function () {
        const text = typeof getRawText === 'function' ? (getRawText() || '') : '';
        const ok = await copyTextToClipboard(text);
        if (!ok) {
            alert('复制失败');
            return;
        }
        copyBtn.textContent = '已复制';
        copyBtn.classList.add('copied');
        setTimeout(function () {
            copyBtn.textContent = '复制 Markdown';
            copyBtn.classList.remove('copied');
        }, 1500);
    });
    bar.appendChild(copyBtn);

    const messageId = typeof getMessageId === 'function' ? getMessageId() : null;
    if (messageId != null) {
        let current = 0;
        const likeBtn = document.createElement('button');
        likeBtn.type = 'button';
        likeBtn.className = 'msg-action-btn msg-like-btn';
        likeBtn.title = '赞';
        likeBtn.textContent = '👍';
        const dislikeBtn = document.createElement('button');
        dislikeBtn.type = 'button';
        dislikeBtn.className = 'msg-action-btn msg-dislike-btn';
        dislikeBtn.title = '踩';
        dislikeBtn.textContent = '👎';

        const applyState = function () {
            likeBtn.classList.toggle('active', current === 1);
            dislikeBtn.classList.toggle('active', current === -1);
        };
        const sendFeedback = async function (val) {
            const prev = current;
            current = (current === val) ? 0 : val;
            applyState();
            try {
                const resp = await fetch('/api/chip/message/feedback', {
                    method: 'POST',
                    headers: {'Content-Type': 'application/json'},
                    body: JSON.stringify({messageId: messageId, feedback: current})
                });
                const data = await resp.json().catch(function () { return null; });
                if (!resp.ok || !data || data.status !== 0) {
                    throw new Error((data && data.message) || '请求失败');
                }
            } catch (e) {
                current = prev;
                applyState();
                alert('反馈提交失败：' + (e.message || e));
            }
        };
        likeBtn.addEventListener('click', function () { sendFeedback(1); });
        dislikeBtn.addEventListener('click', function () { sendFeedback(-1); });
        bar.appendChild(likeBtn);
        bar.appendChild(dislikeBtn);
    }
    contentEl.appendChild(bar);
}

function initUpload() {
    const zone = document.getElementById('upload-zone');
    const input = document.getElementById('file-upload');
    if (zone && input) {
        zone.addEventListener('click', () => input.click());
        zone.addEventListener('dragover', (e) => {
            e.preventDefault();
            zone.classList.add('dragover');
        });
        zone.addEventListener('dragleave', () => zone.classList.remove('dragover'));
        zone.addEventListener('drop', (e) => {
            e.preventDefault();
            zone.classList.remove('dragover');
            if (e.dataTransfer.files.length) handleFileUpload(e.dataTransfer.files);
        });
        input.addEventListener('change', (e) => {
            if (e.target.files.length) handleFileUpload(e.target.files);
            e.target.value = '';
        });
    }

    $('#select-all-sources').on('change', function () {
        const checked = this.checked;
        $('#file-list .source-check').prop('checked', checked);
        $('#file-list .file-item').toggleClass('selected', checked);
        updateSourceCount();
    });

    $(document).on('change', '.source-check', function () {
        $(this).closest('.file-item').toggleClass('selected', this.checked);
        updateSourceCount();
    });

    $(document).on('click', '.remove-file', function () {
        $(this).closest('.file-item').remove();
        updateSourceCount();
    });

    $(document).on('click', '.btn-view-md', function () {
        const $item = $(this).closest('.file-item');
        const fileName = $item.attr('data-filename');
        if (!fileName || $(this).prop('disabled')) return;
        openMarkdownPreview(fileName);
    });

    $(document).on('click', '#md-preview-close', function () {
        closeMarkdownPreview();
    });
    $(document).on('click', '#md-preview-modal', function (e) {
        if (e.target === this) closeMarkdownPreview();
    });

    $('#streaming-toggle').on('click', function () {
        $(this).toggleClass('active');
    });
}

function initChat() {
    const input = document.getElementById('analysis-input');
    const sendBtn = document.getElementById('qa-send-btn');
    if (sendBtn) sendBtn.addEventListener('click', handleQAInput);
    if (input) {
        input.addEventListener('keypress', (e) => {
            if (e.key === 'Enter') {
                e.preventDefault();
                handleQAInput();
            }
        });
    }
    document.querySelectorAll('.suggestion-chip').forEach((chip) => {
        chip.addEventListener('click', () => {
            if (input) {
                input.value = chip.dataset.question || chip.textContent.trim();
                handleQAInput();
            }
        });
    });
}

function initStudio() {
    $('#studio-compare-btn, #source-compare-btn').on('click', () => analyzeWithStream());
}

function existingFileNames() {
    const names = new Set();
    $('#file-list .file-item').each(function () {
        const n = $(this).attr('data-filename');
        if (n) names.add(n);
    });
    return names;
}

function appendFileCard({uploadId, fileName, chipPartNumber, fileSizeMB, status, statusText}) {
    const safeName = escapeHtml(fileName);
    const safeChip = escapeHtml(chipPartNumber);
    const st = status || 'uploading';
    $('#file-list').append(`
        <div class="file-item selected" data-upload-id="${uploadId}" data-filename="${safeName}">
            <input type="checkbox" class="source-check" checked>
            <div class="file-icon">PDF</div>
            <div class="file-info">
                <div class="file-name" title="${safeName}">${safeName}</div>
                <div class="file-size">${fileSizeMB} MB</div>
                <div class="chip-model">
                    <span>型号</span>
                    <input type="text" value="${safeChip}" placeholder="芯片型号">
                </div>
                <div class="upload-progress" aria-live="polite">
                    <div class="upload-progress-track"><span class="upload-progress-bar" style="width:0%"></span></div>
                    <div class="upload-progress-text">准备上传…</div>
                </div>
                <div class="parse-status ${st}" data-status="${st}">${escapeHtml(statusText || '上传中…')}</div>
                <button type="button" class="btn-view-md" disabled title="解析完成后可查看 Markdown">查看</button>
            </div>
            <svg class="file-remove remove-file" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                <line x1="18" y1="6" x2="6" y2="18"></line>
                <line x1="6" y1="6" x2="18" y2="18"></line>
            </svg>
        </div>
    `);
    updateSourceCount();
    const list = document.getElementById('file-list');
    if (list) list.scrollTop = list.scrollHeight;
}

function formatTransferSize(bytes) {
    if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB'];
    const index = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
    const value = bytes / Math.pow(1024, index);
    return `${value >= 10 || index === 0 ? value.toFixed(0) : value.toFixed(1)} ${units[index]}`;
}

function formatElapsed(milliseconds) {
    const seconds = Math.max(0, milliseconds / 1000);
    return seconds < 60 ? `${seconds.toFixed(1)} 秒` : `${Math.floor(seconds / 60)} 分 ${Math.floor(seconds % 60)} 秒`;
}

function setUploadProgress(uploadId, loaded, total, elapsedMs, finished, serverSaveMs) {
    const $progress = $(`.file-item[data-upload-id="${uploadId}"] .upload-progress`);
    if ($progress.length === 0) return;
    const hasTotal = Number.isFinite(total) && total > 0;
    const percent = hasTotal ? Math.min(100, Math.round(loaded / total * 100)) : 0;
    const speed = elapsedMs > 0 ? loaded / (elapsedMs / 1000) : 0;
    $progress.find('.upload-progress-bar').css('width', `${finished ? 100 : percent}%`);
    if (finished) {
        $progress.addClass('complete');
        const serverDetail = Number.isFinite(serverSaveMs) ? ` · 服务器写盘 ${serverSaveMs} ms` : '';
        $progress.find('.upload-progress-text').text(`上传完成 · 用时 ${formatElapsed(elapsedMs)}${serverDetail}`);
        return;
    }
    const amount = hasTotal ? `${formatTransferSize(loaded)} / ${formatTransferSize(total)} (${percent}%)` : formatTransferSize(loaded);
    const rate = speed > 0 ? ` · ${formatTransferSize(speed)}/s` : '';
    $progress.find('.upload-progress-text').text(`${amount}${rate} · ${formatElapsed(elapsedMs)}`);
}

function setCardStatus(uploadId, status, text) {
    const $item = $(`.file-item[data-upload-id="${uploadId}"]`);
    const $status = $item.find('.parse-status');
    $status.removeClass('ready parsing failed missing uploading').addClass(status).attr('data-status', status);
    $status.text(text);
    const $view = $item.find('.btn-view-md');
    if (status === 'ready') {
        $view.prop('disabled', false).attr('title', '查看解析后的 Markdown');
    } else {
        $view.prop('disabled', true).attr('title', '解析完成后可查看 Markdown');
    }
    // 上传完成时此前的来源数可能是 0；必须立即刷新按钮状态，不能等用户重新勾选。
    updateSourceCount();
}

function handleFileUpload(files) {
    if (!files || files.length === 0) return;
    const fileArr = Array.from(files);
    const existing = existingFileNames();
    const accepted = [];

    for (const file of fileArr) {
        if (!file.name.toLowerCase().endsWith('.pdf')) {
            alert(`${file.name} 不是 PDF`);
            continue;
        }
        if (file.size > 50 * 1024 * 1024) {
            alert(`${file.name} 超过 50MB`);
            continue;
        }
        if (existing.has(file.name)) {
            alert(`文件已在列表中：${file.name}`);
            continue;
        }
        accepted.push(file);
        existing.add(file.name);
    }

    const current = $('#file-list .file-item').length;
    if (current + accepted.length > MAX_CHIP_COUNT) {
        alert(`最多只能上传${MAX_CHIP_COUNT}个文件`);
        return;
    }

    accepted.forEach((file) => {
        const uploadId = 'u' + (++uploadSeq) + '_' + Date.now();
        const chipPartNumber = file.name.replace(/\.[^/.]+$/, '');
        const fileSizeMB = (file.size / 1024 / 1024).toFixed(2);

        appendFileCard({
            uploadId,
            fileName: file.name,
            chipPartNumber,
            fileSizeMB,
            status: 'uploading',
            statusText: '上传中…'
        });

        const formData = new FormData();
        formData.append('file', file);
        const uploadStartedAt = performance.now();
        let uploadedBytes = 0;
        let uploadFinished = false;
        const progressTimer = window.setInterval(() => {
            if (!uploadFinished) {
                setUploadProgress(uploadId, uploadedBytes, file.size, performance.now() - uploadStartedAt, false);
            }
        }, 200);
        $.ajax({
            url: '/api/chip/pdf/upload',
            type: 'POST',
            data: formData,
            processData: false,
            contentType: false,
            timeout: UPLOAD_TIMEOUT_MS,
            xhr: function () {
                const xhr = new window.XMLHttpRequest();
                xhr.upload.addEventListener('progress', function (event) {
                    uploadedBytes = event.loaded;
                    setUploadProgress(uploadId, event.loaded, event.lengthComputable ? event.total : file.size,
                        performance.now() - uploadStartedAt, false);
                    if (event.lengthComputable && event.loaded >= event.total) {
                        setCardStatus(uploadId, 'uploading', '文件已发送，等待服务器确认…');
                    }
                });
                return xhr;
            },
            success: function (data) {
                uploadFinished = true;
                window.clearInterval(progressTimer);
                const uploadElapsedMs = performance.now() - uploadStartedAt;
                const serverSaveMs = Number(data.data && data.data[0] && data.data[0].serverSaveMs);
                setUploadProgress(uploadId, file.size, file.size, uploadElapsedMs, true, serverSaveMs);
                if (data.status !== 0) {
                    setCardStatus(uploadId, 'failed', '上传失败：' + (data.message || '未知错误'));
                    return;
                }
                const savedName = (data.data && data.data[0] && data.data[0].fileName) || file.name;
                const $item = $(`.file-item[data-upload-id="${uploadId}"]`);
                $item.attr('data-filename', savedName);
                $item.find('.file-name').text(savedName).attr('title', savedName);
                const serverDetail = Number.isFinite(serverSaveMs) ? `，服务器写盘 ${serverSaveMs} ms` : '';
                setCardStatus(uploadId, 'parsing', `上传完成（${formatElapsed(uploadElapsedMs)}${serverDetail}），PDF 解析中…`);
                pollParseStatus(uploadId, savedName);
            },
            error: function (xhr) {
                uploadFinished = true;
                window.clearInterval(progressTimer);
                const code = xhr && xhr.status ? xhr.status : '网络错误';
                setCardStatus(uploadId, 'failed', `上传失败(${code})，已用时 ${formatElapsed(performance.now() - uploadStartedAt)}`);
            }
        });
    });
}

function pollParseStatus(uploadId, fileName) {
    let tries = 0;
    // Docling 本地运行；布局/表格模型以及按需 OCR 可能需要数分钟。
    const maxTries = 110;
    const timer = setInterval(() => {
        tries += 1;
        $.get('/api/chip/pdf/parse-status', {fileName: fileName}, function (res) {
            if (res.status !== 0 || !res.data) return;
            const st = res.data.parseStatus || 'missing';
            if (st === 'ready') {
                setCardStatus(uploadId, 'ready', '已就绪 (Markdown)');
                clearInterval(timer);
            } else if (st === 'failed') {
                setCardStatus(uploadId, 'failed', 'Markdown 解析失败');
                clearInterval(timer);
            } else if (st === 'parsing') {
                setCardStatus(uploadId, 'parsing', '上传完成，PDF 解析中…');
            } else {
                setCardStatus(uploadId, 'missing', '等待 PDF 解析');
            }
        }).fail(function () {
            if (tries > 5) {
                setCardStatus(uploadId, 'failed', '状态查询失败');
                clearInterval(timer);
            }
        });
        if (tries > maxTries) {
            setCardStatus(uploadId, 'failed', '解析超时');
            clearInterval(timer);
        }
    }, 3000);
}

function openMarkdownPreview(fileName) {
    const $modal = $('#md-preview-modal');
    const $body = $('#md-preview-body');
    const $title = $('#md-preview-title');
    if (!$modal.length) return;
    $title.text(fileName);
    $body.html('<div class="md-preview-loading">加载中…</div>');
    $modal.addClass('active');
    $.get('/api/chip/pdf/markdown', {fileName: fileName}, function (res) {
        if (res.status !== 0 || !res.data || !res.data.markdown) {
            $body.html('<div class="md-preview-error">' + escapeHtml(res.message || '无法加载 Markdown') + '</div>');
            return;
        }
        $body.html('<div class="markdown-body">' + renderMarkdown(res.data.markdown) + '</div>');
        renderMathIn($body.get(0));
    }).fail(function () {
        $body.html('<div class="md-preview-error">加载失败</div>');
    });
}

function closeMarkdownPreview() {
    $('#md-preview-modal').removeClass('active');
    $('#md-preview-body').empty();
}

function getSelectedItems() {
    const items = [];
    $('#file-list .file-item').each(function () {
        if (!$(this).find('.source-check').is(':checked')) return;
        const status = $(this).find('.parse-status').attr('data-status');
        // 只有已生成 Markdown 的来源可进入对比请求。解析中的 PDF 此时文件已上传，
        // 但上下文尚不可用；把它计入会造成“点击对比没有结果”的假象。
        if (status !== 'ready') return;
        const fileName = $(this).attr('data-filename') || $(this).find('.file-name').text();
        if (!fileName) return;
        const chip = $(this).find('.chip-model input').val() || fileName;
        items.push({fileName, chip});
    });
    return items;
}

function updateSourceCount() {
    const n = getSelectedItems().length;
    const total = $('#file-list .file-item').length;
    $('#file-count').text(`${n} 个来源`);
    $('#chat-subtitle').text(n > 0 ? `当前对话将使用 ${n} 个已选来源` : '未选来源：可问通用选型问题');
    const canCompare = n >= MIN_CHIP_COUNT && !compareBusy;
    $('#studio-compare-btn, #source-compare-btn').prop('disabled', !canCompare);
    const hint = n < MIN_CHIP_COUNT
        ? `需至少选择 ${MIN_CHIP_COUNT} 个已解析来源（当前 ${n}）`
        : reportGenerated
            ? '报告已生成；调整来源后可重新生成。'
            : '已选够来源，可以生成对比报告。';
    if (n < MIN_CHIP_COUNT) {
        $('.studio-hint, .source-compare-hint').text(hint);
    } else if (reportGenerated) {
        $('.studio-hint, .source-compare-hint').text(hint);
    } else {
        $('.studio-hint, .source-compare-hint').text(hint);
    }
    $('#select-all-sources').prop('checked', total > 0 && $('#file-list .source-check:checked').length === total);
}

// 报告生成（或从历史打开）后，同步 Studio 按钮与提示状态
function markReportGenerated() {
    reportGenerated = true;
    $('#studio-compare-btn, #source-compare-btn').text('重新生成对比报告');
    updateSourceCount();
}

function refreshQuota() {
    $.get('/api/chip/qa/quota', function (res) {
        if (res.status !== 0 || !res.data) return;
        const d = res.data;
        if (d.unlimited) {
            $('#qa-quota-label').text('免费问答：无限额度');
        } else {
            $('#qa-quota-label').text(`免费问答剩余 ${d.remainingFree}/${d.freeDailyLimit}`);
        }
    });
}

function ensureChatVisible() {
    const qaWelcome = document.getElementById('qa-welcome');
    const qaMessages = document.getElementById('qa-messages');
    if (qaWelcome && qaWelcome.style.display !== 'none') {
        qaWelcome.style.display = 'none';
        qaMessages.style.display = 'flex';
    }
    return qaMessages;
}

function showTyping(label) {
    const typing = document.getElementById('qa-typing');
    const qaMessages = ensureChatVisible();
    if (!typing || !qaMessages) return;
    const labelEl = typing.querySelector('.typing-label');
    if (labelEl) labelEl.textContent = label || '正在思考';
    typing.classList.add('active');
    qaMessages.appendChild(typing);
    qaMessages.scrollTop = qaMessages.scrollHeight;
}

function hideTyping() {
    const typing = document.getElementById('qa-typing');
    if (typing) typing.classList.remove('active');
}

function setStreamingState(el, on) {
    if (!el) return;
    el.classList.toggle('is-streaming', !!on);
}

function addMessage(text, isUser = false, asMarkdown = false) {
    const qaMessages = ensureChatVisible();

    const messageDiv = document.createElement('div');
    messageDiv.className = `qa-message ${isUser ? 'user' : 'assistant'}`;

    const avatar = document.createElement('div');
    avatar.className = `qa-avatar ${isUser ? 'user-avatar' : 'assistant-avatar'}`;
    avatar.textContent = isUser ? 'U' : 'AI';

    const content = document.createElement('div');
    content.className = 'qa-content' + (asMarkdown ? ' streaming-md markdown-body' : '');
    if (asMarkdown) {
        setMarkdownHtml(content, text || '');
    } else {
        content.textContent = text;
    }

    if (isUser) {
        messageDiv.appendChild(content);
        messageDiv.appendChild(avatar);
    } else {
        messageDiv.appendChild(avatar);
        messageDiv.appendChild(content);
    }
    qaMessages.appendChild(messageDiv);
    qaMessages.scrollTop = qaMessages.scrollHeight;
    return content;
}

/** 首包到达前只显示 typing；工具步骤进轨迹面板；报告进气泡 */
function beginAssistantStream(opts) {
    const qaMessages = ensureChatVisible();
    let contentEl = null;
    let renderer = null;
    let started = false;
    const compare = !!(opts && opts.compare);
    const startedAt = Date.now();
    const steps = [];
    let expanded = true;
    let statusText = '正在规划下一步…';

    const wrap = document.createElement('div');
    wrap.className = 'agent-trace';
    wrap.innerHTML = `
        <button type="button" class="agent-trace-toggle" aria-expanded="true">
            <span class="agent-trace-time">思考中…</span>
            <span class="agent-trace-chevron">▾</span>
        </button>
        <div class="agent-trace-body">
            <button type="button" class="agent-trace-summary-btn">
                <span class="agent-trace-summary">准备查阅 datasheet…</span>
                <span class="agent-trace-chevron">▾</span>
            </button>
            <ul class="agent-trace-steps"></ul>
            <div class="agent-trace-status">${statusText}</div>
        </div>`;
    qaMessages.appendChild(wrap);
    qaMessages.scrollTop = qaMessages.scrollHeight;

    const timeEl = wrap.querySelector('.agent-trace-time');
    const summaryEl = wrap.querySelector('.agent-trace-summary');
    const stepsEl = wrap.querySelector('.agent-trace-steps');
    const statusEl = wrap.querySelector('.agent-trace-status');
    const bodyEl = wrap.querySelector('.agent-trace-body');
    const toggleBtn = wrap.querySelector('.agent-trace-toggle');
    const summaryBtn = wrap.querySelector('.agent-trace-summary-btn');

    const tick = setInterval(() => {
        const sec = Math.max(1, Math.round((Date.now() - startedAt) / 1000));
        timeEl.textContent = started ? `工作了 ${formatDuration(sec)}` : `思考了 ${formatDuration(sec)}`;
    }, 500);

    function setExpanded(on) {
        expanded = on;
        wrap.classList.toggle('collapsed', !on);
        toggleBtn.setAttribute('aria-expanded', on ? 'true' : 'false');
    }
    toggleBtn.addEventListener('click', () => setExpanded(!expanded));
    summaryBtn.addEventListener('click', () => setExpanded(!expanded));

    function refreshSummary() {
        let reads = 0, greps = 0, lists = 0, other = 0;
        steps.forEach((s) => {
            if (s.toolName === 'datasheet_read') reads++;
            else if (s.toolName === 'datasheet_grep') greps++;
            else if (s.toolName === 'datasheet_ls') lists++;
            else other++;
        });
        const parts = [];
        if (lists) parts.push(`${lists} 次列举`);
        if (reads) parts.push(`${reads} 次读取`);
        if (greps) parts.push(`${greps} 次搜索`);
        if (other) parts.push(`${other} 个工具`);
        summaryEl.textContent = parts.length
            ? `查阅 datasheet：${parts.join('，')}`
            : '准备查阅 datasheet…';
    }

    function upsertStep(ev) {
        const id = ev.toolCallId || `${ev.toolName}-${steps.length}`;
        let step = steps.find((s) => s.id === id);
        if (!step) {
            step = {id, toolName: ev.toolName || 'tool', summary: ev.summary || ev.toolName, done: false, error: false};
            steps.push(step);
            const li = document.createElement('li');
            li.className = 'agent-trace-step';
            li.dataset.id = id;
            li.innerHTML = `<span class="agent-trace-step-icon">${stepIcon(ev.toolName)}</span><span class="agent-trace-step-text"></span>`;
            stepsEl.appendChild(li);
            step.el = li;
        }
        step.toolName = ev.toolName || step.toolName;
        if (ev.summary) step.summary = ev.summary;
        if (ev.phase === 'end') {
            step.done = true;
            step.error = !!ev.isError;
        }
        const textEl = step.el.querySelector('.agent-trace-step-text');
        textEl.textContent = step.summary;
        step.el.classList.toggle('is-running', ev.phase === 'start');
        step.el.classList.toggle('is-done', step.done && !step.error);
        step.el.classList.toggle('is-error', step.error);
        refreshSummary();
        qaMessages.scrollTop = qaMessages.scrollHeight;
    }

    function ensureBubble() {
        if (started) return;
        started = true;
        hideTyping();
        statusText = '正在生成报告…';
        statusEl.textContent = statusText;
        contentEl = addMessage('', false, true);
        if (compare) contentEl.classList.add('compare-report-bubble');
        setStreamingState(contentEl, true);
        renderer = createThrottledRenderer(contentEl, MD_THROTTLE_MS);
        // 把轨迹面板移到报告气泡上方（同一条助手消息视觉组）
        const msg = contentEl.closest('.qa-message');
        if (msg && wrap.parentNode === qaMessages) {
            qaMessages.insertBefore(wrap, msg);
        }
    }

    return {
        onTool(ev) {
            hideTyping();
            if (!wrap.isConnected) {
                qaMessages.appendChild(wrap);
            }
            upsertStep(ev);
            if (ev.phase === 'start') {
                statusEl.textContent = '正在查阅 datasheet…';
            } else {
                statusEl.textContent = steps.length >= 3
                    ? '查阅完成，即将输出报告…'
                    : '正在规划下一步…';
            }
        },
        onDelta(text) {
            ensureBubble();
            renderer.update(text);
            qaMessages.scrollTop = qaMessages.scrollHeight;
        },
        onReplace(text) {
            ensureBubble();
            renderer.flush(text);
            qaMessages.scrollTop = qaMessages.scrollHeight;
        },
        finish(text) {
            clearInterval(tick);
            const sec = Math.max(1, Math.round((Date.now() - startedAt) / 1000));
            timeEl.textContent = `工作了 ${formatDuration(sec)}`;
            statusEl.textContent = steps.length ? '完成' : '';
            if (!steps.length) {
                wrap.remove();
            } else {
                setExpanded(false);
            }
            if (!started) {
                hideTyping();
                contentEl = addMessage(text || '', false, true);
                if (compare) contentEl.classList.add('compare-report-bubble');
            } else {
                renderer.flush(text || '');
            }
            setStreamingState(contentEl, false);
            return contentEl;
        },
        getContentEl() {
            return contentEl;
        },
        ensureBubble
    };
}

function formatDuration(totalSec) {
    const s = Math.max(0, totalSec | 0);
    if (s < 60) return `${s}s`;
    const m = Math.floor(s / 60);
    const r = s % 60;
    return r ? `${m}m ${r}s` : `${m}m`;
}

function stepIcon(toolName) {
    if (toolName === 'datasheet_grep') return '⌕';
    if (toolName === 'datasheet_read') return '▤';
    if (toolName === 'datasheet_ls') return '☰';
    if (toolName === 'datasheet_prepare') return '◎';
    return '›';
}

async function handleQAInput() {
    if (qaBusy) return;
    const input = document.getElementById('analysis-input');
    const question = (input && input.value || '').trim();
    if (!question) return;

    input.value = '';
    addMessage(question, true);
    qaBusy = true;
    showTyping('正在思考');

    const streamUi = beginAssistantStream();
    let full = '';
    let qaErrored = false;
    let qaMessageId = null;

    try {
        const selected = getSelectedItems();
        const response = await fetch('/api/chip/qa/stream', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({
                question: question,
                sessionId: qaSessionId,
                fileList: selected.map((i) => i.fileName),
                chipPartNumberList: selected.map((i) => i.chip),
                language: $('#language-select').val() || 'zh',
                modelName: DEFAULT_MODEL
            })
        });
        if (!response.ok) throw new Error(await response.text() || '请求失败');

        await readSseJsonStream(response, (obj) => {
            if (obj.type === 'session') {
                qaSessionId = Number(obj.content) || qaSessionId;
            } else if (obj.type === 'tool' && obj.content) {
                try {
                    streamUi.onTool(typeof obj.content === 'string' ? JSON.parse(obj.content) : obj.content);
                } catch (e) { /* ignore */ }
            } else if (obj.type === 'message' && obj.content) {
                full += obj.content;
                streamUi.onDelta(full);
            } else if (obj.type === 'quota') {
                try {
                    const q = JSON.parse(obj.content);
                    if (q.unlimited) {
                        $('#qa-quota-label').text('免费问答：无限额度');
                    } else {
                        $('#qa-quota-label').text(`免费问答剩余 ${q.remainingFree}/${q.freeDailyLimit}`);
                    }
                } catch (e) { /* ignore */ }
            } else if (obj.type === 'done') {
                try {
                    const d = JSON.parse(obj.content);
                    if (d && d.messageId != null) qaMessageId = d.messageId;
                } catch (e) { /* 无 messageId 时只显示复制按钮 */ }
            } else if (obj.type === 'error') {
                qaErrored = true;
                const el = streamUi.finish(full);
                appendErrorBanner(el, obj.content || '出错了');
            }
        });
        if (!qaErrored) {
            const el = streamUi.finish(full || '（无回复）');
            if (full) {
                attachMessageActions(el, function () { return full; }, function () { return qaMessageId; });
            }
        }
    } catch (e) {
        const el = streamUi.finish(full);
        appendErrorBanner(el, '问答失败：' + (e.message || e));
    } finally {
        hideTyping();
        qaBusy = false;
        refreshQuota();
    }
}

async function analyzeWithStream() {
    const selected = getSelectedItems();
    if (selected.length < MIN_CHIP_COUNT) {
        alert(`请至少勾选 ${MIN_CHIP_COUNT} 个来源`);
        return;
    }
    if (compareBusy) return;
    compareBusy = true;
    updateSourceCount();

    const chipLabel = selected.map((i) => i.chip).join(' vs ');
    addMessage(`生成 Pin2Pin 对比报告：${chipLabel}`, true);

    const progress = $('#studio-progress');
    const fill = $('#studio-progress-fill');
    progress.show();
    fill.width('5%');
    const start = Date.now();
    const timer = setInterval(() => {
        const sec = (Date.now() - start) / 1000;
        fill.width(Math.min(95, (sec / 120) * 95) + '%');
    }, 200);

    showTyping('正在生成报告');
    const streamUi = beginAssistantStream({compare: true});
    let fullResponse = '';
    let compareMessageId = null;
    let reportModel = null;

    try {
        const response = await fetch('/api/chip/analyze/stream', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({
                fileList: selected.map((i) => i.fileName),
                chipPartNumberList: selected.map((i) => i.chip),
                stream: true,
                language: $('#language-select').val() || 'zh',
                modelName: DEFAULT_MODEL
            })
        });
        if (!response.ok) throw new Error(await response.text() || '请求失败');

        let compareErrored = false;
        await readSseJsonStream(response, (obj) => {
            if (obj.type === 'session') {
                // compare 与后续 QA 追问共用同一会话，history 自动带上本次报告
                qaSessionId = Number(obj.content) || qaSessionId;
            } else if (obj.type === 'tool' && obj.content) {
                try {
                    streamUi.onTool(typeof obj.content === 'string' ? JSON.parse(obj.content) : obj.content);
                } catch (e) { /* ignore */ }
            } else if ((obj.type === 'text_delta' || obj.type === 'message') && obj.content) {
                fullResponse += obj.content;
                streamUi.onDelta(fullResponse);
            } else if (obj.type === 'replace' && obj.content) {
                // 后端清理了 JSON 包裹等附加内容，整体重渲染保证展示与落库一致
                fullResponse = obj.content;
                streamUi.onReplace(fullResponse);
            } else if (obj.type === 'done') {
                try {
                    const d = JSON.parse(obj.content);
                    if (d && d.messageId != null) compareMessageId = d.messageId;
                } catch (e) { /* 无 messageId 时只显示复制按钮 */ }
            } else if (obj.type === 'report_model' && obj.content) {
                try {
                    reportModel = typeof obj.content === 'string' ? JSON.parse(obj.content) : obj.content;
                    if (reportModel && typeof reportModel.markdown === 'string') {
                        fullResponse = reportModel.markdown;
                    }
                } catch (e) { /* 旧服务或不完整事件时保留 Markdown 降级路径 */ }
            } else if (obj.type === 'error') {
                compareErrored = true;
                const el = streamUi.finish(fullResponse);
                appendErrorBanner(el, obj.content || '分析失败');
            }
        });
        if (!compareErrored) {
            const assistantContent = streamUi.finish(fullResponse);
            if (reportModel) renderStructuredReport(assistantContent, reportModel);
            fill.width('100%');
            if (!fullResponse) {
                assistantContent.textContent = '未收到分析内容';
                setStudioSummary('', '未收到分析内容');
            } else {
                attachMessageActions(assistantContent, function () { return fullResponse; }, function () { return compareMessageId; });
                setStudioSummary(fullResponse, null);
                markReportGenerated();
            }
            loadHistory();
        }
    } catch (e) {
        const assistantContent = streamUi.finish(fullResponse);
        appendErrorBanner(assistantContent, '对比失败：' + (e.message || e));
        setStudioSummary('', '对比失败：' + (e.message || e));
    } finally {
        hideTyping();
        clearInterval(timer);
        setTimeout(() => progress.hide(), 800);
        compareBusy = false;
        updateSourceCount();
    }
}

function setStudioSummary(fullMarkdown, errorText) {
    const box = $('#studio-report');
    if (errorText) {
        box.html(`<div class="empty-desc">${escapeHtml(errorText)}</div>`);
        return;
    }
    const text = (fullMarkdown || '').trim();
    if (!text) {
        box.html('<div class="empty-desc">暂无摘要</div>');
        return;
    }
    // 先还原为纯文本，再取首个有内容的段落作为摘要，避免泄漏 Markdown 语法
    const plain = markdownToPlainText(text);
    let summary = plain.split(/\n\s*\n/).map((p) => p.trim()).find((p) => p.length > 20) || plain;
    summary = summary.replace(/\s+/g, ' ').trim();
    if (!summary) {
        box.html('<div class="empty-desc">暂无摘要</div>');
        return;
    }
    if (summary.length > 280) summary = summary.slice(0, 280) + '…';
    box.html(
        `<div class="studio-summary">
            <div class="studio-summary-label">报告摘要</div>
            <div class="studio-summary-body">${escapeHtml(summary)}</div>
            <div class="studio-summary-hint">完整报告已在中间对话中展示</div>
        </div>`
    );
}

function appendReportToChat(title, markdown) {
    if (!markdown) return;
    addMessage(title || '历史对比报告', true);
    const el = addMessage('', false, true);
    el.classList.add('compare-report-bubble');
    setMarkdownHtml(el, markdown);
    attachMessageActions(el, function () { return markdown; }, function () { return null; });
    const qaMessages = document.getElementById('qa-messages');
    if (qaMessages) qaMessages.scrollTop = qaMessages.scrollHeight;
}

function loadHistory() {
    $.get('/api/chip/compare/records', {pageNum: 1, pageSize: 8}, function (res) {
        const box = $('#studio-history');
        if (res.status !== 0 || !res.data || !res.data.length) {
            box.html('<div class="empty-desc">暂无历史记录</div>');
            return;
        }
        const list = res.data;
        box.empty();
        list.forEach((item) => {
            const title = `${item.firstChipPartNumber || ''} vs ${item.secondChipPartNumber || ''}`;
            const time = item.createTime || '';
            const el = $(`<div class="studio-history-item"><div>${escapeHtml(title)}</div><div class="meta">${escapeHtml(time)}</div></div>`);
            el.on('click', function () {
                if (item.result) {
                    setStudioSummary(item.result, null);
                    appendReportToChat(`查看历史报告：${title}`, item.result);
                    markReportGenerated();
                } else if (item.id) {
                    window.open(`/api/chip/compare/result?id=${item.id}&type=md`, '_blank');
                }
            });
            box.append(el);
        });
    }).fail(function () {
        $('#studio-history').html('<div class="empty-desc">历史加载失败</div>');
    });
}

function simulateAIResponse() {}
function simulateProgress() {}
function renderReportTab() {}
function updateAnalyzeButton() { updateSourceCount(); }
function restoreUI() {}
function initAnalysisUI() {
    return {
        progressBar: $('#studio-progress-fill'),
        reportPanel: $('#studio-report'),
        streamingContent: $('#studio-md')
    };
}
function updateAnalysisUI() {}
