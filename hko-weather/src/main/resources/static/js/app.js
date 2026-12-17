/* 香港逐日天气 · 列表与采集进度（原生 JS，无第三方依赖） */
(function () {
    'use strict';

    var API_RECORDS = '/api/weather/records';
    var API_COLLECT_RUN = '/api/collect/run';
    var POLL_INTERVAL_MS = 1500;
    var MAX_POLL_FAILURES = 5;
    var MESSAGE_LIMIT = 15;

    var dom = {};
    var state = {
        page: 1,
        size: 10,
        keyword: '',
        sort: 'date_desc',
        total: 0,
        loading: false,
        listRequest: null,
        batch: null,
        pollTimer: null,
        pollFailures: 0,
        pollVersion: 0
    };

    /* ---------------------------------------------------------------- */
    /* 基础工具                                                          */
    /* ---------------------------------------------------------------- */
    function byId(id) { return document.getElementById(id); }

    function pick(object, camelKey, snakeKey) {
        if (!object) { return null; }
        if (object[camelKey] !== undefined && object[camelKey] !== null) { return object[camelKey]; }
        if (snakeKey && object[snakeKey] !== undefined && object[snakeKey] !== null) { return object[snakeKey]; }
        return null;
    }

    function cell(text, className) {
        var td = document.createElement('td');
        td.textContent = text === null || text === undefined ? '' : String(text);
        if (className) { td.className = className; }
        return td;
    }

    function badge(text, kind) {
        var span = document.createElement('span');
        span.className = 'badge ' + (kind || 'muted');
        span.textContent = text;
        return span;
    }

    function stateRow(colspan, title, desc, kind) {
        var tr = document.createElement('tr');
        var td = document.createElement('td');
        td.colSpan = colspan;
        var box = document.createElement('div');
        box.className = 'state-block';
        if (kind === 'loading') {
            var spinner = document.createElement('div');
            spinner.className = 'spinner';
            box.appendChild(spinner);
        }
        var heading = document.createElement('p');
        heading.className = 'state-title';
        heading.textContent = title;
        box.appendChild(heading);
        if (desc) {
            var para = document.createElement('p');
            para.className = 'state-desc';
            para.textContent = desc;
            box.appendChild(para);
        }
        td.appendChild(box);
        tr.appendChild(td);
        return tr;
    }

    /* 统一请求封装：兼容 {code,message,data}，非 2xx 抛错并带上后端 message */
    async function request(url, options) {
        var config = Object.assign({ headers: { 'Accept': 'application/json' } }, options || {});
        var timeout = AbortSignal.timeout(20000);
        config.signal = config.signal ? AbortSignal.any([config.signal, timeout]) : timeout;
        var response = await fetch(url, config);
        var text = await response.text();
        var payload = null;
        if (text) {
            try { payload = JSON.parse(text); } catch (e) { payload = null; }
        }
        if (!response.ok) {
            var message = (payload && payload.message) || ('请求失败（HTTP ' + response.status + '）');
            var httpError = new Error(message);
            httpError.status = response.status;
            throw httpError;
        }
        if (!payload) { throw new Error('响应不是合法 JSON'); }
        if (typeof payload.code === 'number' && payload.code !== 0) {
            throw new Error(payload.message || '接口返回失败');
        }
        return payload.data;
    }

    function setNotice(element, kind, text) {
        element.className = 'notice is-show is-' + kind;
        element.textContent = text;
    }

    function hideNotice(element) {
        element.className = 'notice';
        element.textContent = '';
    }

    /* ---------------------------------------------------------------- */
    /* 列表四态                                                          */
    /* ---------------------------------------------------------------- */
    function renderListState(kind, message) {
        document.body.dataset.listState = kind;
        if (kind !== 'success') window.HkoOverview.showState(kind);
        var body = dom.recordsBody;
        body.replaceChildren();

        if (kind === 'loading') {
            for (var i = 0; i < 5; i++) {
                var tr = document.createElement('tr');
                for (var c = 0; c < 7; c++) {
                    var td = document.createElement('td');
                    var bar = document.createElement('span');
                    bar.className = 'skeleton';
                    td.appendChild(bar);
                    tr.appendChild(td);
                }
                body.appendChild(tr);
            }
            return;
        }
        if (kind === 'empty') {
            body.appendChild(stateRow(7, '没有匹配的天气记录',
                '换个关键词或日期前缀试试；若库中确实为空，请先执行一次手动采集。'));
            return;
        }
        if (kind === 'error') {
            body.appendChild(stateRow(7, '加载失败', message || '未知错误，请稍后重试。'));
            return;
        }
    }

    function renderRows(list) {
        window.HkoOverview.showRecords(list);
        var body = dom.recordsBody;
        body.replaceChildren();
        var fragment = document.createDocumentFragment();

        list.forEach(function (row) {
            var tr = document.createElement('tr');

            var obsDate = pick(row, 'obsDate', 'obs_date');
            var dateText = obsDate ? String(obsDate) : '—';
            var weekday = weekdayOf(obsDate);
            var dateCell = cell('');
            var detailLink = document.createElement('a');
            detailLink.href = 'detail.html?id=' + encodeURIComponent(row.id);
            detailLink.setAttribute('aria-label', '查看 ' + dateText + ' 的天气详情');
            if (state.keyword && dateText.startsWith(state.keyword)) {
                var match = document.createElement('mark');
                match.textContent = state.keyword;
                detailLink.append(match, dateText.slice(state.keyword.length));
            } else {
                detailLink.textContent = dateText;
            }
            dateCell.appendChild(detailLink);
            if (weekday) {
                var weekdayText = document.createElement('small');
                weekdayText.textContent = weekday;
                dateCell.appendChild(weekdayText);
            }
            tr.appendChild(dateCell);

            tr.appendChild(cell(formatClimate(pick(row, 'maxtC', 'maxt_c'), 1), 'num'));
            tr.appendChild(cell(formatClimate(pick(row, 'tempC', 'temp_c'), 1), 'num'));
            tr.appendChild(cell(formatClimate(pick(row, 'mintC', 'mint_c'), 1), 'num'));
            tr.appendChild(cell(formatClimate(pick(row, 'rhPct', 'rh_pct'), 1), 'num'));
            tr.appendChild(cell(formatClimate(pick(row, 'mslpHpa', 'mslp_hpa'), 1), 'num'));

            var statusCell = document.createElement('td');
            var missing = pick(row, 'missingFields', 'missing_fields');
            if (missing) {
                statusCell.appendChild(badge('缺测：' + String(missing).split(';').join('、'), 'warn'));
            }
            if (row.favorited) { statusCell.appendChild(badge('已收藏', 'info')); }
            if (!statusCell.hasChildNodes()) { statusCell.textContent = '—'; }
            tr.appendChild(statusCell);

            fragment.appendChild(tr);
        });
        body.appendChild(fragment);
    }

    function formatClimate(value, digits) {
        if (value === null || value === undefined || value === '') { return '—'; }
        var num = Number(value);
        if (!Number.isFinite(num)) { return '—'; }
        return num.toFixed(digits);
    }

    function weekdayOf(isoDate) {
        if (!isoDate) { return ''; }
        var parts = String(isoDate).split('-').map(Number);
        if (parts.length !== 3 || parts.some(function (n) { return !Number.isFinite(n); })) { return ''; }
        var date = new Date(parts[0], parts[1] - 1, parts[2]);
        if (Number.isNaN(date.getTime())) { return ''; }
        return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][date.getDay()];
    }

    /* ---------------------------------------------------------------- */
    /* 查询与分页                                                        */
    /* ---------------------------------------------------------------- */
    async function loadRecords() {
        if (state.listRequest) { state.listRequest.abort(); }
        var current = new AbortController();
        state.listRequest = current;
        state.loading = true;
        renderListState('loading');
        setBusy(true);
        renderPagination();
        hideNotice(dom.listNotice);

        try {
            var params = new URLSearchParams();
            params.set('page', String(state.page));
            params.set('size', String(state.size));
            params.set('sort', state.sort);
            if (state.keyword) { params.set('keyword', state.keyword); }

            var data = await request(API_RECORDS + '?' + params.toString(), { signal: current.signal });
            if (current !== state.listRequest) { return; }
            state.total = Number(data.total || 0);

            var totalPages = Math.max(1, Math.ceil(state.total / state.size));
            if (state.total > 0 && state.page > totalPages) {
                state.page = totalPages;
                return loadRecords();
            }

            var list = Array.isArray(data.list) ? data.list : [];
            if (list.length === 0) {
                renderListState('empty');
            } else {
                renderListState('success');
                renderRows(list);
            }
        } catch (error) {
            if (current !== state.listRequest) { return; }
            renderListState('error', error.message);
            state.total = 0;
        } finally {
            if (current === state.listRequest) {
                state.loading = false;
                state.listRequest = null;
                setBusy(false);
                renderPagination();
            }
        }
    }

    function renderPagination() {
        var totalPages = Math.max(1, Math.ceil(state.total / state.size));
        dom.pagerInfo.textContent = '第 ' + state.page + ' / ' + totalPages + ' 页 · 共 ' + state.total + ' 条';
        dom.prevBtn.disabled = state.page <= 1 || state.loading;
        dom.nextBtn.disabled = state.page >= totalPages || state.loading;
        dom.jumpInput.max = String(totalPages);
        dom.jumpInput.disabled = state.loading || totalPages <= 1;
        dom.jumpInput.value = '';
        dom.listMeta.textContent = state.loading ? '正在加载…' : document.body.dataset.listState === 'error'
            ? '查询未完成' : state.total.toLocaleString('zh-CN') + ' 条记录';
    }

    function setBusy(busy) {
        dom.searchBtn.disabled = busy;
        dom.resetBtn.disabled = busy;
        dom.searchBtn.textContent = busy ? '查询中…' : '查询';
    }

    function applyFormAndSearch(resetPage) {
        state.keyword = (dom.keyword.value || '').trim();
        state.sort = dom.sort.value;
        state.size = Number(dom.size.value) || 10;
        if (resetPage) { state.page = 1; }
        loadRecords();
    }

    /* ---------------------------------------------------------------- */
    /* 采集与进度                                                        */
    /* ---------------------------------------------------------------- */
    async function startCollect() {
        if (state.batch && state.batch.status === 'RUNNING') {
            startPolling(state.batch.batchNo);
            return;
        }
        dom.collectBtn.disabled = true;
        dom.collectBtn.textContent = '提交中…';
        setNotice(dom.collectNotice, 'info', '正在提交采集请求…');

        try {
            var data = await request(API_COLLECT_RUN, { method: 'POST' });
            state.batch = {
                batchNo: data.batchNo,
                status: data.status || 'RUNNING',
                currentStep: '排队中',
                progressPercent: 0,
                files: [],
                messages: []
            };
            renderBatch(state.batch);
            setNotice(dom.collectNotice, 'info',
                '批次 ' + data.batchNo + ' 已启动，正在轮询进度（每 1.5 秒）。');
            startPolling(data.batchNo);
        } catch (error) {
            if (error.status === 409) {
                setNotice(dom.collectNotice, 'warn', error.message + '，正在接管该批次的进度显示。');
                await resumeLatestBatch(true);
            } else {
                setNotice(dom.collectNotice, 'error', '启动采集失败：' + error.message);
                dom.collectBtn.disabled = false;
                dom.collectBtn.textContent = '开始采集';
            }
        }
    }

    function startPolling(batchNo) {
        clearPolling();
        state.pollFailures = 0;
        dom.collectBtn.disabled = true;
        dom.collectBtn.textContent = '采集中…';
        pollBatch(batchNo, state.pollVersion);
    }

    function clearPolling() {
        state.pollVersion += 1;
        if (state.pollTimer !== null) {
            window.clearTimeout(state.pollTimer);
            state.pollTimer = null;
        }
    }

    async function pollBatch(batchNo, version) {
        try {
            var batch = await request('/api/collect/batches/' + encodeURIComponent(batchNo));
            if (version !== state.pollVersion) { return; }
            if (state.pollFailures) { hideNotice(dom.collectNotice); }
            state.pollFailures = 0;
            state.batch = batch;
            renderBatch(batch);
            if (batch.status !== 'RUNNING') {
                clearPolling();
                onBatchFinished(batch);
                return;
            }
        } catch (error) {
            if (version !== state.pollVersion) { return; }
            state.pollFailures += 1;
            if (state.pollFailures >= MAX_POLL_FAILURES) {
                clearPolling();
                setNotice(dom.collectNotice, 'error',
                    '进度查询连续失败，已停止轮询：' + error.message);
                dom.collectBtn.disabled = false;
                dom.collectBtn.textContent = '重试进度查询';
                return;
            } else {
                setNotice(dom.collectNotice, 'warn',
                    '进度查询失败（第 ' + state.pollFailures + ' 次），稍后自动重试：' + error.message);
            }
        }
        state.pollTimer = window.setTimeout(function () { pollBatch(batchNo, version); }, POLL_INTERVAL_MS);
    }

    async function resumeLatestBatch(force) {
        dom.collectBtn.disabled = true;
        try {
            var batches = await request('/api/collect/batches?limit=1');
            if (!Array.isArray(batches) || batches.length === 0) {
                if (force) { setNotice(dom.collectNotice, 'warn', '没有可接管的批次记录。'); }
                return;
            }
            var latest = batches[0];
            state.batch = latest;
            renderBatch(latest);
            if (latest.status === 'RUNNING') {
                setNotice(dom.collectNotice, 'info',
                    '检测到运行中的批次 ' + latest.batchNo + '，已恢复进度显示。');
                startPolling(latest.batchNo);
            } else {
                setNotice(dom.collectNotice, statusClass(latest.status) === 'ok' ? 'success' : 'warn',
                    '最近批次 ' + latest.batchNo + ' · ' + statusLabel(latest.status));
            }
        } catch (error) {
            setNotice(dom.collectNotice, 'warn', '未能读取最近批次：' + error.message);
        } finally {
            if (!state.batch || state.batch.status !== 'RUNNING') {
                dom.collectBtn.disabled = false;
                dom.collectBtn.textContent = '开始采集';
            }
        }
    }

    function onBatchFinished(batch) {
        var result = batch.importResult;
        if (batch.status === 'SUCCESS') {
            var text = '采集完成';
            if (result) {
                text += '：合并 ' + result.mergedDates + ' 天，新增 ' + result.inserted
                    + '，更新 ' + result.updated + '，未变化 ' + result.unchanged
                    + '，失败 ' + result.invalid + '。';
            }
            setNotice(dom.collectNotice, 'success', text);
        } else {
            setNotice(dom.collectNotice, 'error',
                '批次结束（' + statusLabel(batch.status) + '）：'
                + (batch.failureReason || '详见下方批次消息与文件说明。'));
        }
        dom.collectBtn.disabled = false;
        dom.collectBtn.textContent = '开始采集';
        loadRecords();
    }

    function renderBatch(batch) {
        if (!batch) { return; }
        var percent = Math.max(0, Math.min(100, Number(batch.progressPercent || 0)));
        dom.progressBar.style.width = percent + '%';
        dom.progress.setAttribute('aria-valuenow', String(percent));

        dom.batchStatus.textContent = statusLabel(batch.status);
        dom.batchStatus.className = 'badge ' + statusClass(batch.status);
        dom.batchStep.textContent = batch.currentStep || '—';

        var result = batch.importResult;
        if (result) {
            dom.importSummary.textContent = '新增 ' + result.inserted + ' · 更新 ' + result.updated
                + ' · 未变化 ' + result.unchanged + ' · 无效 ' + result.invalid
                + ' · 耗时 ' + (batch.durationMs == null ? '—' : batch.durationMs + ' ms');
        } else {
            dom.importSummary.textContent = '';
        }

        renderBatchFiles(batch.files || []);
        renderMessages(batch.messages || []);
    }

    function renderBatchFiles(files) {
        dom.batchFiles.replaceChildren();
        if (!files.length) {
            dom.batchFiles.appendChild(stateRow(5, '尚未开始采集',
                '点击右上角「开始采集」，本表将显示五个官方文件的处理情况。'));
            return;
        }
        var fragment = document.createDocumentFragment();
        files.forEach(function (file) {
            var tr = document.createElement('tr');
            tr.appendChild(cell(file.code + (file.label ? ' · ' + file.label : '')));

            var phaseCell = document.createElement('td');
            phaseCell.appendChild(badge(statusLabel(file.phase), statusClass(file.phase)));
            tr.appendChild(phaseCell);

            tr.appendChild(cell(strategyLabel(file.resolveStrategy)));
            tr.appendChild(cell(file.rowsParsed == null ? '—' : String(file.rowsParsed), 'num'));

            var note = file.error
                || (file.resolveStrategy === 'FALLBACK' ? '目录页未命中，已按固定官方入口下载' : '');
            tr.appendChild(cell(note, note ? 'wrap-cell muted-text' : 'wrap-cell'));
            fragment.appendChild(tr);
        });
        dom.batchFiles.appendChild(fragment);
    }

    function renderMessages(messages) {
        dom.batchMessages.replaceChildren();
        var recent = messages.slice(Math.max(0, messages.length - MESSAGE_LIMIT));
        if (!recent.length) {
            var empty = document.createElement('li');
            empty.className = 'muted-text';
            empty.textContent = '暂无消息。';
            dom.batchMessages.appendChild(empty);
            return;
        }
        recent.forEach(function (line) {
            var li = document.createElement('li');
            li.className = 'mono';
            li.textContent = line;
            dom.batchMessages.appendChild(li);
        });
        dom.batchMessages.scrollTop = dom.batchMessages.scrollHeight;
    }

    function statusLabel(status) {
        var map = {
            RUNNING: '运行中', SUCCESS: '成功', PARTIAL: '部分成功', FAILED: '失败',
            PENDING: '待处理', RESOLVING: '解析目录', DOWNLOADING: '下载中', PARSING: '解析中',
            DONE: '完成'
        };
        return map[status] || status || '未开始';
    }

    function statusClass(status) {
        if (status === 'SUCCESS' || status === 'DONE') { return 'ok'; }
        if (status === 'FAILED') { return 'err'; }
        if (status === 'PARTIAL' || status === 'RESOLVING' || status === 'DOWNLOADING'
            || status === 'PARSING') { return 'warn'; }
        if (status === 'RUNNING') { return 'info'; }
        return 'muted';
    }

    function strategyLabel(strategy) {
        if (strategy === 'PAGE_MATCH') { return '目录页命中'; }
        if (strategy === 'FALLBACK') { return '固定入口'; }
        return '—';
    }

    /* ---------------------------------------------------------------- */
    /* 事件绑定与初始化                                                  */
    /* ---------------------------------------------------------------- */
    function bindEvents() {
        dom.searchForm.addEventListener('submit', function (event) {
            event.preventDefault();
            applyFormAndSearch(true);
        });

        dom.resetBtn.addEventListener('click', function () {
            dom.keyword.value = '';
            dom.sort.value = 'date_desc';
            dom.size.value = '10';
            state.page = 1;
            applyFormAndSearch(true);
        });

        dom.size.addEventListener('change', function () {
            applyFormAndSearch(true);
        });

        dom.prevBtn.addEventListener('click', function () {
            if (state.page > 1) {
                state.page -= 1;
                loadRecords();
            }
        });

        dom.nextBtn.addEventListener('click', function () {
            var totalPages = Math.max(1, Math.ceil(state.total / state.size));
            if (state.page < totalPages) {
                state.page += 1;
                loadRecords();
            }
        });

        dom.jumpInput.addEventListener('keydown', function (event) {
            if (event.key !== 'Enter') { return; }
            var target = Number(dom.jumpInput.value);
            var totalPages = Math.max(1, Math.ceil(state.total / state.size));
            if (!Number.isInteger(target) || target < 1 || target > totalPages) {
                setNotice(dom.listNotice, 'warn', '请输入 1 到 ' + totalPages + ' 之间的页码。');
                return;
            }
            state.page = Math.trunc(target);
            loadRecords();
        });

        dom.collectBtn.addEventListener('click', startCollect);

        window.addEventListener('beforeunload', clearPolling);
    }

    document.addEventListener('DOMContentLoaded', function () {
        dom.searchForm = byId('search-form');
        dom.keyword = byId('keyword');
        dom.sort = byId('sort');
        dom.size = byId('size');
        dom.searchBtn = byId('search-btn');
        dom.resetBtn = byId('reset-btn');
        dom.listNotice = byId('list-notice');
        dom.listMeta = byId('list-meta');
        dom.recordsBody = byId('records-body');
        dom.prevBtn = byId('prev-btn');
        dom.nextBtn = byId('next-btn');
        dom.jumpInput = byId('jump-input');
        dom.pagerInfo = byId('pager-info');
        dom.collectBtn = byId('collect-btn');
        dom.collectNotice = byId('collect-notice');
        dom.progress = byId('progress');
        dom.progressBar = byId('progress-bar');
        dom.batchStatus = byId('batch-status');
        dom.batchStep = byId('batch-step');
        dom.importSummary = byId('import-summary');
        dom.batchFiles = byId('batch-files');
        dom.batchMessages = byId('batch-messages');

        bindEvents();
        // 从助手统计卡片进入时，沿用列表的年月筛选与分页。
        var period = new URLSearchParams(window.location.search).get('keyword');
        if (period && /^\d{4}(?:-(?:0[1-9]|1[0-2]))?$/.test(period)) {
            dom.keyword.value = state.keyword = period;
        }
        loadRecords();
        resumeLatestBatch(false);
    });
})();
