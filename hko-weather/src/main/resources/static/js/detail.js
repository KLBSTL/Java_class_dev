(function () {
    'use strict';

    var UI = window.HkoUI;
    var dom = {};
    var state = {
        recordId: null,
        favorite: null,
        busy: false,
        favoriteLoaded: false
    };

    function renderDetail(record) {
        UI.renderPanel(dom.detailState, 'success');
        dom.detailContent.hidden = false;
        dom.detailGrid.replaceChildren();

        var items = [
            ['日期', record.obsDate, ''],
            ['最高气温', record.maxtC, '℃'],
            ['平均气温', record.tempC, '℃'],
            ['最低气温', record.mintC, '℃'],
            ['平均相对湿度', record.rhPct, '%'],
            ['平均气压', record.mslpHpa, 'hPa']
        ];
        items.forEach(function (item, index) {
            var wrapper = document.createElement('div');
            wrapper.className = 'detail-item';
            var dt = document.createElement('dt');
            dt.textContent = item[0];
            var dd = document.createElement('dd');
            if (index === 0) {
                var weekday = UI.weekdayOf(item[1]);
                dd.textContent = (UI.pick(record, 'obsDate', 'obs_date') || '—')
                    + (weekday ? ' ' + weekday : '');
            } else {
                dd.textContent = item[1] == null ? '—' : UI.formatClimate(item[1], 1) + ' ' + item[2];
            }
            wrapper.appendChild(dt);
            wrapper.appendChild(dd);
            dom.detailGrid.appendChild(wrapper);
        });

        var missing = UI.pick(record, 'missingFields', 'missing_fields');
        var station = UI.pick(record, 'stationName', 'station_name') || '香港天文台总部';
        dom.detailMeta.textContent = station
            + (missing ? ' · 缺测：' + String(missing).split(';').join('、') : ' · 五项齐全');

        dom.detailBatch.textContent = '采集批次 ' + (record.batchNo || '—') + ' · 完成时间 ' + UI.formatDateTime(record.finishedAt);
        var sourceUrl = UI.pick(record, 'sourceUrl', 'source_url');
        dom.detailSource.replaceChildren();
        if (sourceUrl && /^https?:\/\//i.test(sourceUrl)) {
            var link = document.createElement('a');
            link.href = sourceUrl;
            link.target = '_blank';
            link.rel = 'noopener noreferrer';
            link.textContent = '查看官方数据来源页';
            dom.detailSource.appendChild(link);
        } else {
            dom.detailSource.textContent = '来源页未记录。';
        }
    }

    async function loadDetail() {
        UI.renderPanel(dom.detailState, 'loading', { title: '正在加载当日观测…' });
        dom.detailContent.hidden = true;
        dom.detailMeta.textContent = '';
        try {
            var record = await UI.request('/api/weather/records/' + encodeURIComponent(state.recordId));
            dom.favoritePanel.hidden = false;
            renderDetail(record);
            loadFavorite();
        } catch (error) {
            if (error.status === 404) {
                UI.renderPanel(dom.detailState, 'empty', {
                    title: '记录不存在',
                    desc: '该 ID 没有对应的天气记录，可能已被清理。',
                    retryText: '返回列表',
                    retry: function () { window.location.href = 'index.html'; }
                });
            } else {
                UI.renderPanel(dom.detailState, 'error', {
                    title: '加载失败',
                    desc: error.message,
                    retry: loadDetail
                });
            }
            dom.favoriteBtn.disabled = true;
            dom.saveNoteBtn.disabled = true;
        }
    }

    async function loadFavorite() {
        state.favoriteLoaded = false;
        UI.hideNotice(dom.favoriteNotice);
        dom.favoriteState.textContent = '正在查询';
        dom.retryFavoriteBtn.hidden = true;
        updateControls();
        try {
            var page = await UI.request('/api/favorites?recordId='
                + encodeURIComponent(state.recordId) + '&page=1&size=1');
            state.favorite = (page.list && page.list.length > 0) ? page.list[0] : null;
            state.favoriteLoaded = true;
            renderFavoriteState();
        } catch (error) {
            UI.setNotice(dom.favoriteNotice, 'warn', '收藏状态读取失败：' + error.message);
            dom.favoriteState.textContent = '状态未知';
            dom.retryFavoriteBtn.hidden = false;
        }
    }

    function renderFavoriteState() {
        var favorited = !!state.favorite;
        dom.favoriteState.textContent = favorited ? '已收藏' : '未收藏';
        dom.favoriteState.className = 'badge ' + (favorited ? 'ok' : 'muted');
        dom.noteInput.value = favorited && state.favorite.note ? state.favorite.note : '';
        updateControls();
    }

    function updateControls() {
        var locked = state.busy || !state.favoriteLoaded;
        dom.favoriteBtn.hidden = !!state.favorite;
        dom.saveNoteBtn.hidden = !state.favorite;
        dom.removeFavoriteBtn.hidden = !state.favorite;
        dom.favoriteBtn.disabled = locked;
        dom.saveNoteBtn.disabled = locked;
        dom.removeFavoriteBtn.disabled = locked;
        dom.noteInput.disabled = locked;
    }

    function setBusy(busy) {
        state.busy = busy;
        updateControls();
    }

    async function createFavorite() {
        if (state.busy) { return; }
        setBusy(true);
        UI.hideNotice(dom.favoriteNotice);
        try {
            var created = await UI.request('/api/favorites', {
                method: 'POST',
                body: JSON.stringify({ recordId: Number(state.recordId), note: dom.noteInput.value })
            });
            state.favorite = created;
            renderFavoriteState();
            UI.setNotice(dom.favoriteNotice, 'success', '已收藏。');
        } catch (error) {
            if (error.status === 409) {
                await loadFavorite();
                if (state.favoriteLoaded) { UI.setNotice(dom.favoriteNotice, 'warn', '该日期已收藏，已读取现有备注。'); }
            } else {
                UI.setNotice(dom.favoriteNotice, 'error',
                    '收藏失败：' + error.message + '（可再次点击重试）');
            }
        } finally {
            setBusy(false);
        }
    }

    async function saveNote() {
        if (state.busy || !state.favorite) { return; }
        setBusy(true);
        UI.hideNotice(dom.favoriteNotice);
        try {
            var updated = await UI.request('/api/favorites/' + encodeURIComponent(state.favorite.id), {
                method: 'PUT',
                body: JSON.stringify({ note: dom.noteInput.value })
            });
            state.favorite = updated;
            renderFavoriteState();
            UI.setNotice(dom.favoriteNotice, 'success', '备注已保存。');
        } catch (error) {
            if (error.status === 404) {
                state.favorite = null;
                dom.favoriteState.textContent = '未收藏';
                dom.favoriteState.className = 'badge muted';
                UI.setNotice(dom.favoriteNotice, 'warn', '该收藏已取消，可使用当前备注重新收藏。');
            } else {
                UI.setNotice(dom.favoriteNotice, 'error', '保存失败：' + error.message + '（可重试）');
            }
        } finally {
            setBusy(false);
        }
    }

    async function removeFavorite() {
        if (state.busy || !state.favorite) { return; }
        var accepted = await UI.confirmDialog({
            title: '取消收藏',
            message: '将删除该记录的收藏与备注，是否继续？',
            okText: '取消收藏',
            cancelText: '保留'
        });
        if (!accepted) { return; }

        setBusy(true);
        UI.hideNotice(dom.favoriteNotice);
        try {
            await UI.request('/api/favorites/' + encodeURIComponent(state.favorite.id), { method: 'DELETE' });
            state.favorite = null;
            renderFavoriteState();
            UI.setNotice(dom.favoriteNotice, 'success', '已取消收藏。');
        } catch (error) {
            if (error.status === 404) {
                state.favorite = null;
                renderFavoriteState();
                UI.setNotice(dom.favoriteNotice, 'warn', '该收藏已不存在，状态已刷新。');
            } else {
                UI.setNotice(dom.favoriteNotice, 'error', '取消失败：' + error.message + '（可重试）');
            }
        } finally {
            setBusy(false);
        }
    }

    document.addEventListener('DOMContentLoaded', function () {
        dom.detailState = document.getElementById('detail-state');
        dom.detailContent = document.getElementById('detail-content');
        dom.detailGrid = document.getElementById('detail-grid');
        dom.detailMeta = document.getElementById('detail-meta');
        dom.detailBatch = document.getElementById('detail-batch');
        dom.favoritePanel = document.getElementById('favorite-panel');
        dom.retryFavoriteBtn = document.getElementById('retry-favorite-btn');
        dom.detailSource = document.getElementById('detail-source');
        dom.favoriteState = document.getElementById('favorite-state');
        dom.favoriteNotice = document.getElementById('favorite-notice');
        dom.noteInput = document.getElementById('note-input');
        dom.favoriteBtn = document.getElementById('favorite-btn');
        dom.saveNoteBtn = document.getElementById('save-note-btn');
        dom.removeFavoriteBtn = document.getElementById('remove-favorite-btn');

        dom.retryFavoriteBtn.addEventListener('click', loadFavorite);
        dom.favoriteBtn.addEventListener('click', createFavorite);
        dom.saveNoteBtn.addEventListener('click', saveNote);
        dom.removeFavoriteBtn.addEventListener('click', removeFavorite);

        var params = new URLSearchParams(window.location.search);
        var id = Number(params.get('id'));
        if (!Number.isSafeInteger(id) || id <= 0 || !/^[1-9]\d*$/.test(params.get('id') || '')) {
            UI.renderPanel(dom.detailState, 'error', {
                title: '缺少有效的记录 ID',
                desc: '请从天气列表点击日期进入详情页。',
                retryText: '返回列表',
                retry: function () { window.location.href = 'index.html'; }
            });
            return;
        }
        state.recordId = id;
        loadDetail();
    });
})();
