(function () {
    'use strict';

    var UI = window.HkoUI;
    var dom = {};
    var fav = { page: 1, size: 10, keyword: '', total: 0, loading: false };
    var log = { page: 1, size: 10, status: '', total: 0, loading: false };
    var busyFavoriteIds = {};

    var COLSPAN = 9;

    /* ------------------------------ 收藏 ------------------------------ */
    async function loadFavorites(message) {
        if (fav.request) { fav.request.abort(); }
        var request = new AbortController();
        fav.request = request;
        fav.loading = true;
        renderFavPager();
        UI.hideNotice(dom.favNotice);
        dom.favBody.replaceChildren(UI.stateRow(COLSPAN, '正在加载收藏…', '', 'loading'));

        try {
            var params = new URLSearchParams();
            params.set('page', String(fav.page));
            params.set('size', String(fav.size));
            if (fav.keyword) { params.set('keyword', fav.keyword); }

            var data = await UI.request('/api/favorites?' + params.toString(), {signal: request.signal});
            if (request.signal.aborted) { return; }
            fav.total = Number(data.total || 0);

            if (fav.page > Math.max(1, data.pages)) {
                fav.page = Math.max(1, data.pages);
                return loadFavorites(message);
            }
            if (!data.list || data.list.length === 0) {
                dom.favBody.replaceChildren(UI.stateRow(COLSPAN, fav.keyword ? '没有匹配的收藏' : '还没有收藏',
                    fav.keyword ? '可更换关键词或重置查询。' : '在天气列表进入某一天详情，点击「收藏」即可加入这里。', 'empty'));
            } else {
                renderFavoriteRows(data.list);
            }
            if (typeof message === 'string') { UI.setNotice(dom.favNotice, 'info', message); }
        } catch (error) {
            if (request.signal.aborted) { return; }
            dom.favBody.replaceChildren(UI.stateRow(COLSPAN, '收藏加载失败', error.message, 'error', loadFavorites));
            UI.setNotice(dom.favNotice, 'error', '收藏加载失败：' + error.message);
            fav.total = 0;
        } finally {
            if (fav.request === request) { fav.loading = false; renderFavPager(); }
        }
    }

    function renderFavoriteRows(list) {
        var fragment = document.createDocumentFragment();
        list.forEach(function (item) {
            var tr = document.createElement('tr');
            var obsDate = UI.pick(item, 'obsDate', 'obs_date');
            var weekday = UI.weekdayOf(obsDate);
            var dateCell = UI.cell('');
            var detailLink = document.createElement('a');
            detailLink.href = 'detail.html?id=' + encodeURIComponent(item.recordId);
            detailLink.textContent = obsDate + (weekday ? ' ' + weekday : '');
            dateCell.appendChild(detailLink);
            tr.appendChild(dateCell);
            tr.appendChild(UI.cell(UI.formatClimate(UI.pick(item, 'maxtC', 'maxt_c'), 1), 'num'));
            tr.appendChild(UI.cell(UI.formatClimate(UI.pick(item, 'tempC', 'temp_c'), 1), 'num'));
            tr.appendChild(UI.cell(UI.formatClimate(UI.pick(item, 'mintC', 'mint_c'), 1), 'num'));
            tr.appendChild(UI.cell(UI.formatClimate(UI.pick(item, 'rhPct', 'rh_pct'), 1), 'num'));
            tr.appendChild(UI.cell(UI.formatClimate(UI.pick(item, 'mslpHpa', 'mslp_hpa'), 1), 'num'));

            tr.appendChild(UI.cell(UI.formatDateTime(item.createdAt)));
            var noteCell = UI.cell(item.note || '—', item.note ? 'wrap-cell' : 'wrap-cell muted-text');
            tr.appendChild(noteCell);

            var actionCell = document.createElement('td');
            var edit = document.createElement('button');
            edit.type = 'button';
            edit.className = 'btn ghost';
            edit.textContent = '改备注';
            edit.addEventListener('click', function () { openNoteDialog(item); });

            var remove = document.createElement('button');
            remove.type = 'button';
            remove.className = 'btn danger';
            remove.textContent = '取消收藏';
            remove.addEventListener('click', function () { deleteFavorite(item); });

            actionCell.appendChild(edit);
            actionCell.appendChild(document.createTextNode(' '));
            actionCell.appendChild(remove);
            tr.appendChild(actionCell);
            fragment.appendChild(tr);
        });
        dom.favBody.replaceChildren(fragment);
    }

    function renderFavPager() {
        var totalPages = Math.max(1, Math.ceil(fav.total / fav.size));
        dom.favPagerInfo.textContent = fav.loading ? '' : '第 ' + fav.page + ' / ' + totalPages + ' 页 · 共 ' + fav.total + ' 条';
        dom.favPrev.disabled = fav.page <= 1 || fav.loading;
        dom.favNext.disabled = fav.page >= totalPages || fav.loading;
        dom.favMeta.textContent = fav.keyword ? '筛选：' + fav.keyword : '全部收藏';
    }

    function openNoteDialog(item) {
        if (busyFavoriteIds[item.id]) { return; }
        var dialog = document.createElement('dialog');
        dialog.className = 'dialog';

        var title = document.createElement('h2');
        title.textContent = '修改备注 · ' + (UI.pick(item, 'obsDate', 'obs_date') || '');
        var label = document.createElement('label');
        label.className = 'hint';
        label.textContent = '备注（最长 255 字符，清空表示删除备注）';
        var textarea = document.createElement('textarea');
        textarea.className = 'note-area';
        textarea.id = 'edit-favorite-note';
        label.htmlFor = textarea.id;
        textarea.maxLength = 255;
        textarea.value = item.note || '';

        var feedback = document.createElement('p');
        feedback.setAttribute('role', 'alert');
        dialog.setAttribute('aria-label', title.textContent);
        var actions = document.createElement('div');
        actions.className = 'dialog-actions';
        var cancel = document.createElement('button');
        cancel.type = 'button';
        cancel.className = 'btn ghost';
        cancel.textContent = '取消';
        var save = document.createElement('button');
        save.type = 'button';
        save.className = 'btn primary';
        save.textContent = '保存';

        cancel.addEventListener('click', function () { dialog.close('cancel'); });
        save.addEventListener('click', async function () {
            if (busyFavoriteIds[item.id]) { return; }
            busyFavoriteIds[item.id] = true;
            save.disabled = true;
            textarea.disabled = true;
            cancel.disabled = true;
            UI.hideNotice(feedback);
            save.textContent = '保存中…';
            try {
                await UI.request('/api/favorites/' + encodeURIComponent(item.id), {
                    method: 'PUT',
                    body: JSON.stringify({ note: textarea.value })
                });
                dialog.close('saved');
                await loadFavorites('备注已保存。');
            } catch (error) {
                cancel.disabled = false;
                textarea.disabled = false;
                save.disabled = false;
                save.textContent = '保存';
                if (error.status === 404) {
                    dialog.close('gone');
                    await loadFavorites('该收藏已不存在，正在刷新列表。');
                } else {
                    UI.setNotice(feedback, 'error', '保存备注失败：' + error.message + '（可重试）');
                }
            } finally {
                delete busyFavoriteIds[item.id];
            }
        });

        actions.appendChild(cancel);
        actions.appendChild(save);
        dialog.appendChild(title);
        dialog.appendChild(label);
        dialog.appendChild(textarea);
        dialog.appendChild(feedback);
        dialog.addEventListener('cancel', function (event) { if (save.disabled) { event.preventDefault(); } });
        dialog.appendChild(actions);
        dialog.addEventListener('close', function () { dialog.remove(); });
        document.body.appendChild(dialog);
        dialog.showModal();
        textarea.focus();
    }

    async function deleteFavorite(item) {
        if (busyFavoriteIds[item.id]) { return; }
        var accepted = await UI.confirmDialog({
            title: '取消收藏',
            message: '将删除 ' + (UI.pick(item, 'obsDate', 'obs_date') || '该记录') + ' 的收藏与备注。',
            okText: '取消收藏',
            cancelText: '保留'
        });
        if (!accepted) { return; }

        busyFavoriteIds[item.id] = true;
        try {
            await UI.request('/api/favorites/' + encodeURIComponent(item.id), { method: 'DELETE' });
            await loadFavorites('已取消收藏。');
        } catch (error) {
            if (error.status === 404) {
                await loadFavorites('该收藏已不存在，正在刷新列表。');
            } else {
                UI.setNotice(dom.favNotice, 'error', '取消失败：' + error.message + '（可重试）');
            }
        } finally {
            delete busyFavoriteIds[item.id];
        }
    }

    /* ------------------------------ 日志 ------------------------------ */
    async function loadLogs() {
        if (log.request) { log.request.abort(); }
        var request = new AbortController();
        log.request = request;
        log.loading = true;
        renderLogPager();
        UI.hideNotice(dom.logNotice);
        dom.logBody.replaceChildren(UI.stateRow(9, '正在加载采集日志…', '', 'loading'));

        try {
            var params = new URLSearchParams();
            params.set('page', String(log.page));
            params.set('size', String(log.size));
            if (log.status) { params.set('status', log.status); }

            var data = await UI.request('/api/collect/logs?' + params.toString(), {signal: request.signal});
            if (request.signal.aborted) { return; }
            log.total = Number(data.total || 0);

            if (!data.list || data.list.length === 0) {
                dom.logBody.replaceChildren(UI.stateRow(9,
                    log.status ? '没有该状态的批次' : '还没有采集日志',
                    '在天气列表点击「开始采集」后，这里会出现批次记录。', 'empty'));
            } else {
                renderLogRows(data.list);
            }
        } catch (error) {
            if (request.signal.aborted) { return; }
            dom.logBody.replaceChildren(UI.stateRow(9, '日志加载失败', error.message, 'error', loadLogs));
            UI.setNotice(dom.logNotice, 'error', '日志加载失败：' + error.message);
            log.total = 0;
        } finally {
            if (log.request === request) { log.loading = false; renderLogPager(); }
        }
    }

    function renderLogRows(list) {
        var fragment = document.createDocumentFragment();
        list.forEach(function (item) {
            var tr = document.createElement('tr');
            var batchNo = UI.pick(item, 'batchNo', 'batch_no');
            tr.appendChild(UI.cell(batchNo || '—'));

            var statusCell = document.createElement('td');
            statusCell.appendChild(UI.badge(item.status || '—', statusKind(item.status)));
            tr.appendChild(statusCell);

            tr.appendChild(UI.cell(UI.formatDateTime(UI.pick(item, 'startedAt', 'started_at'))));
            tr.appendChild(UI.cell(item.durationMs == null ? '—' : item.durationMs + ' ms', 'num'));
            tr.appendChild(UI.cell(item.insertedRows == null ? '—' : item.insertedRows, 'num'));
            tr.appendChild(UI.cell(item.updatedRows == null ? '—' : item.updatedRows, 'num'));
            tr.appendChild(UI.cell(item.skippedRows == null ? '—' : item.skippedRows, 'num'));
            tr.appendChild(UI.cell(item.failedRows == null ? '—' : item.failedRows, 'num'));

            var actionCell = document.createElement('td');
            var detailBtn = document.createElement('button');
            detailBtn.type = 'button';
            detailBtn.className = 'btn ghost';
            detailBtn.textContent = '详情';
            detailBtn.addEventListener('click', function () { openLogDetail(batchNo); });
            actionCell.appendChild(detailBtn);
            tr.appendChild(actionCell);

            fragment.appendChild(tr);
        });
        dom.logBody.replaceChildren(fragment);
    }

    function renderLogPager() {
        var totalPages = Math.max(1, Math.ceil(log.total / log.size));
        dom.logPagerInfo.textContent = log.loading ? '' : '第 ' + log.page + ' / ' + totalPages + ' 页 · 共 ' + log.total + ' 条';
        dom.logPrev.disabled = log.page <= 1 || log.loading;
        dom.logNext.disabled = log.page >= totalPages || log.loading;
    }

    function statusKind(status) {
        if (status === 'SUCCESS') { return 'ok'; }
        if (status === 'FAILED') { return 'err'; }
        if (status === 'PARTIAL') { return 'warn'; }
        if (status === 'RUNNING') { return 'info'; }
        return 'muted';
    }

    function openLogDetail(batchNo) {
        var dialog = document.createElement('dialog');
        dialog.className = 'dialog';

        var title = document.createElement('h2');
        title.textContent = '批次详情 · ' + batchNo;
        dialog.setAttribute('aria-label', title.textContent);
        var body = document.createElement('div');
        body.className = 'dialog-body';
        var actions = document.createElement('div');
        actions.className = 'dialog-actions';
        var close = document.createElement('button');
        close.type = 'button';
        close.className = 'btn ghost';
        close.textContent = '关闭';
        close.addEventListener('click', function () { dialog.close(); });
        var retry = document.createElement('button');
        retry.type = 'button';
        retry.className = 'btn primary';
        retry.textContent = '重试';
        retry.hidden = true;

        actions.appendChild(retry);
        actions.appendChild(close);
        dialog.appendChild(title);
        dialog.appendChild(body);
        dialog.appendChild(actions);
        dialog.addEventListener('close', function () { dialog.remove(); });
        document.body.appendChild(dialog);

        async function load() {
            retry.hidden = true;
            UI.renderPanel(body, 'loading', { title: '正在加载批次详情…' });
            try {
                var detail = await UI.request('/api/collect/logs/' + encodeURIComponent(batchNo));
                renderLogDetail(body, detail);
            } catch (error) {
                UI.renderPanel(body, 'error', { title: '加载失败', desc: error.message });
                retry.hidden = false;
                retry.onclick = load;
            }
        }

        load();
        dialog.showModal();
    }

    function renderLogDetail(container, detail) {
        UI.renderPanel(container, 'success');
        container.replaceChildren();

        var chips = [
            ['状态', detail.status || '—'],
            ['触发方式', detail.triggerType === 'MANUAL' ? '手动' : detail.triggerType || '—'],
            ['开始', UI.formatDateTime(UI.pick(detail, 'startedAt', 'started_at'))],
            ['结束', UI.formatDateTime(UI.pick(detail, 'finishedAt', 'finished_at'))],
            ['耗时', detail.durationMs == null ? '—' : detail.durationMs + ' ms'],
            ['成功文件', (detail.successFiles == null ? '—' : detail.successFiles)
                + ' / ' + (detail.totalFiles == null ? '—' : detail.totalFiles)],
            ['解析行数', detail.fetchedRows == null ? '—' : detail.fetchedRows],
            ['新增', detail.insertedRows == null ? '—' : detail.insertedRows],
            ['更新', detail.updatedRows == null ? '—' : detail.updatedRows],
            ['跳过', detail.skippedRows == null ? '—' : detail.skippedRows],
            ['失败', detail.failedRows == null ? '—' : detail.failedRows]
        ];

        var summary = document.createElement('div');
        summary.className = 'log-summary';
        chips.forEach(function (chip) {
            var wrap = document.createElement('span');
            wrap.className = 'log-chip';
            wrap.appendChild(document.createTextNode(chip[0] + '：'));
            var strong = document.createElement('b');
            strong.textContent = String(chip[1]);
            wrap.appendChild(strong);
            summary.appendChild(wrap);
        });
        container.appendChild(summary);

        if (detail.message) {
            var message = document.createElement('p');
            message.className = 'notice is-show ' + (detail.status === 'SUCCESS' ? 'is-success' : 'is-warn');
            message.textContent = '摘要：' + detail.message;
            container.appendChild(message);
        }

    }

    /* ------------------------------ 绑定 ------------------------------ */
    document.addEventListener('DOMContentLoaded', function () {
        dom.favNotice = document.getElementById('fav-notice');
        dom.favBody = document.getElementById('fav-body');
        dom.favMeta = document.getElementById('fav-meta');
        dom.favSearchForm = document.getElementById('fav-search-form');
        dom.favKeyword = document.getElementById('fav-keyword');
        dom.favResetBtn = document.getElementById('fav-reset-btn');
        dom.favPrev = document.getElementById('fav-prev');
        dom.favNext = document.getElementById('fav-next');
        dom.favPagerInfo = document.getElementById('fav-pager-info');

        dom.logNotice = document.getElementById('log-notice');
        dom.logBody = document.getElementById('log-body');
        dom.logStatus = document.getElementById('log-status');
        dom.logPrev = document.getElementById('log-prev');
        dom.logNext = document.getElementById('log-next');
        dom.logPagerInfo = document.getElementById('log-pager-info');

        dom.favSearchForm.addEventListener('submit', function (event) {
            event.preventDefault();
            fav.keyword = (dom.favKeyword.value || '').trim();
            fav.page = 1;
            loadFavorites();
        });

        dom.favResetBtn.addEventListener('click', function () {
            dom.favKeyword.value = '';
            fav.keyword = '';
            fav.page = 1;
            loadFavorites();
        });

        dom.favPrev.addEventListener('click', function () {
            if (fav.page > 1) { fav.page -= 1; loadFavorites(); }
        });

        dom.favNext.addEventListener('click', function () {
            var totalPages = Math.max(1, Math.ceil(fav.total / fav.size));
            if (fav.page < totalPages) { fav.page += 1; loadFavorites(); }
        });

        dom.logStatus.addEventListener('change', function () {
            log.status = dom.logStatus.value;
            log.page = 1;
            loadLogs();
        });

        dom.logPrev.addEventListener('click', function () {
            if (log.page > 1) { log.page -= 1; loadLogs(); }
        });

        dom.logNext.addEventListener('click', function () {
            var totalPages = Math.max(1, Math.ceil(log.total / log.size));
            if (log.page < totalPages) { log.page += 1; loadLogs(); }
        });

        loadFavorites();
        loadLogs();
    });
})();
