/* 共享工具：请求封装、四态渲染、确认对话框、格式化 */
window.HkoUI = (function () {
    'use strict';

    async function request(url, options) {
        var config = Object.assign({ headers: { 'Accept': 'application/json' } }, options || {});
        config.headers = Object.assign({}, config.headers);
        if (config.body && !config.headers['Content-Type']) {
            config.headers['Content-Type'] = 'application/json';
        }
        var response = await fetch(url, config);
        var text = await response.text();
        var payload = null;
        if (text) {
            try { payload = JSON.parse(text); } catch (e) { payload = null; }
        }
        if (!response.ok) {
            var error = new Error((payload && payload.message) || ('请求失败（HTTP ' + response.status + '）'));
            error.status = response.status;
            throw error;
        }
        if (!payload) { throw new Error('响应不是合法 JSON'); }
        if (typeof payload.code === 'number' && payload.code !== 0) {
            throw new Error(payload.message || '接口返回失败');
        }
        return payload.data;
    }

    function pick(object, camelKey, snakeKey) {
        if (!object) { return null; }
        if (object[camelKey] !== undefined && object[camelKey] !== null) { return object[camelKey]; }
        if (snakeKey && object[snakeKey] !== undefined && object[snakeKey] !== null) { return object[snakeKey]; }
        return null;
    }

    function formatClimate(value, digits) {
        if (value === null || value === undefined || value === '') { return '—'; }
        var num = Number(value);
        return Number.isFinite(num) ? num.toFixed(digits === undefined ? 1 : digits) : '—';
    }

    function weekdayOf(isoDate) {
        if (!isoDate) { return ''; }
        var parts = String(isoDate).split('-').map(Number);
        if (parts.length !== 3 || parts.some(function (n) { return !Number.isFinite(n); })) { return ''; }
        var date = new Date(parts[0], parts[1] - 1, parts[2]);
        return Number.isNaN(date.getTime())
            ? ''
            : ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][date.getDay()];
    }

    function formatDateTime(value) {
        if (!value) { return '—'; }
        var date = new Date(value);
        if (Number.isNaN(date.getTime())) { return String(value); }
        var pad = function (n) { return String(n).padStart(2, '0'); };
        return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate())
            + ' ' + pad(date.getHours()) + ':' + pad(date.getMinutes()) + ':' + pad(date.getSeconds());
    }

    function badge(text, kind) {
        var span = document.createElement('span');
        span.className = 'badge ' + (kind || 'muted');
        span.textContent = text;
        return span;
    }

    function setNotice(element, kind, text) {
        if (!element) { return; }
        element.className = 'notice is-show is-' + kind;
        element.textContent = text;
    }

    function hideNotice(element) {
        if (!element) { return; }
        element.className = 'notice';
        element.textContent = '';
    }

    function cell(text, className) {
        var td = document.createElement('td');
        td.textContent = text === null || text === undefined ? '' : String(text);
        if (className) { td.className = className; }
        return td;
    }

    /** tbody 内的四态占位行 */
    function stateRow(colspan, title, desc, kind, retryHandler) {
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
        if (typeof retryHandler === 'function') {
            var retry = document.createElement('button');
            retry.type = 'button';
            retry.className = 'btn ghost';
            retry.textContent = '重试';
            retry.addEventListener('click', retryHandler);
            box.appendChild(retry);
        }
        td.appendChild(box);
        tr.appendChild(td);
        return tr;
    }

    /** 页面级四态容器渲染（div），返回基础元素 */
    function renderPanel(container, kind, options) {
        var opts = options || {};
        container.replaceChildren();
        if (kind === 'success') { return; }

        var box = document.createElement('div');
        box.className = 'state-block';
        if (kind === 'loading') {
            var spinner = document.createElement('div');
            spinner.className = 'spinner';
            box.appendChild(spinner);
        }
        var heading = document.createElement('p');
        heading.className = 'state-title';
        heading.textContent = opts.title || '加载中…';
        box.appendChild(heading);

        if (opts.desc) {
            var para = document.createElement('p');
            para.className = 'state-desc';
            para.textContent = opts.desc;
            box.appendChild(para);
        }
        if (typeof opts.retry === 'function') {
            var retry = document.createElement('button');
            retry.type = 'button';
            retry.className = 'btn ghost';
            retry.textContent = opts.retryText || '重试';
            retry.addEventListener('click', opts.retry);
            box.appendChild(retry);
        }
        container.appendChild(box);
    }

    function confirmDialog(options) {
        var opts = options || {};
        return new Promise(function (resolve) {
            var dialog = document.createElement('dialog');
            dialog.className = 'dialog';

            var title = document.createElement('h2');
            title.textContent = opts.title || '请确认';
            dialog.setAttribute('aria-label', title.textContent);
            var message = document.createElement('p');
            message.textContent = opts.message || '';

            var actions = document.createElement('div');
            actions.className = 'dialog-actions';
            var cancel = document.createElement('button');
            cancel.type = 'button';
            cancel.className = 'btn ghost';
            cancel.textContent = opts.cancelText || '取消';
            var ok = document.createElement('button');
            ok.type = 'button';
            ok.className = 'btn danger';
            ok.textContent = opts.okText || '确认';

            cancel.addEventListener('click', function () { dialog.close('cancel'); });
            ok.addEventListener('click', function () { dialog.close('ok'); });
            dialog.addEventListener('close', function () {
                var accepted = dialog.returnValue === 'ok';
                dialog.remove();
                resolve(accepted);
            });

            actions.appendChild(cancel);
            actions.appendChild(ok);
            dialog.appendChild(title);
            if (opts.message) { dialog.appendChild(message); }
            dialog.appendChild(actions);
            document.body.appendChild(dialog);
            dialog.showModal();
        });
    }

    return {
        request: request,
        pick: pick,
        formatClimate: formatClimate,
        weekdayOf: weekdayOf,
        formatDateTime: formatDateTime,
        badge: badge,
        cell: cell,
        setNotice: setNotice,
        hideNotice: hideNotice,
        stateRow: stateRow,
        renderPanel: renderPanel,
        confirmDialog: confirmDialog
    };
})();
