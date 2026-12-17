(() => {
    const sky = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 2v2m-7 1 1.5 1.5M2 12h2m15-7-1.5 1.5M7 12a5 5 0 0 1 9.7-1.7"/><path d="M8 21a4 4 0 1 1 1.4-7.8 5.5 5.5 0 0 1 10.5 1.7A3.1 3.1 0 0 1 19 21Z"/></svg>';
    const launcher = document.createElement('button');
    launcher.type = 'button';
    launcher.className = 'assistant-launcher';
    launcher.innerHTML = sky + '天气助手';
    launcher.setAttribute('aria-haspopup', 'dialog');
    const dialog = document.createElement('dialog');
    dialog.className = 'weather-assistant';
    dialog.setAttribute('aria-labelledby', 'assistant-title');
    dialog.innerHTML = [
        '<header>', sky, '<h2 id="assistant-title">天气助手</h2><span>香港 · 2020–2024</span>',
        '<button type="button" data-close aria-label="关闭天气助手"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 6 12 12M6 18 18 6"/></svg></button></header>',
        '<div class="as-body"><div class="as-examples" aria-label="示例问题"></div>',
        '<div class="as-chat" role="log" aria-live="polite" aria-label="问答记录"></div></div>',
        '<form><div class="as-send">',
        '<textarea id="as-input" rows="1" maxlength="300" placeholder="输入日期或问题…" aria-label="你的问题" aria-describedby="as-privacy" required></textarea>',
        '<button type="submit" aria-label="发送" title="发送" disabled><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 20V4m-7 7 7-7 7 7"/></svg></button>',
        '</div><small id="as-privacy">问题可能发送至 DeepSeek</small></form>'
    ].join('');
    document.body.append(launcher, dialog);
    const form = dialog.querySelector('form');
    const submit = form.querySelector('button');
    const input = dialog.querySelector('textarea');
    const chat = dialog.querySelector('.as-chat');
    const examples = dialog.querySelector('.as-examples');
    let busy = false;

    function updateInput() {
        input.style.height = 'auto';
        input.style.height = input.scrollHeight + 'px';
        submit.disabled = busy || !input.value.trim();
    }

    function line(className, text) {
        const row = document.createElement('div');
        row.className = className;
        row.textContent = text;
        chat.append(row);
        while (chat.children.length > 20) chat.firstElementChild.remove();
        if (dialog.open) row.scrollIntoView({block:'nearest'});
        return row;
    }

    function renderAnswer(row, {text, records, summary}) {
        if (summary) {
            renderSummary(row, summary);
            return;
        }
        // Only format the known daily observation. Preserve other answers verbatim.
        const day = /^(\d{4}-\d\d-\d\d) 香港总站：平均气温 (.+?)，最高 (.+?)，最低 (.+?)，平均相对湿度 (.+?)，平均气压 (.+?)。$/.exec(text);
        const daily = day && records.length === 1 && records[0].date === day[1];
        row.textContent = text;
        if (daily) {
            const [, date, mean, high, low, humidity, pressure] = day;
            row.classList.add('as-day');
            row.replaceChildren();
            for (const [label, value] of [['日均温', mean], ['最低', low], ['最高', high], ['湿度', humidity], ['气压', pressure]]) {
                const item = document.createElement('div');
                const number = document.createElement('b');
                number.textContent = value;
                item.append(label, number);
                row.append(item);
            }
            row.setAttribute('aria-label', date + ' 香港总站');
        }
        for (const record of records) {
            const link = document.createElement('a');
            link.href = 'detail.html?id=' + encodeURIComponent(record.id);
            link.textContent = record.date + (daily ? ' 详情 →' : ' →');
            row.append(link);
        }
    }

    function renderSummary(row, {title, scope, entries, note}) {
        row.classList.add('as-summary');
        const heading = document.createElement('div');
        heading.textContent = title;
        const range = document.createElement('span');
        range.textContent = scope;
        row.replaceChildren(heading, range);
        for (const {label, value, coverage, id, period} of entries) {
            const item = document.createElement('div');
            const name = document.createElement(period ? 'a' : 'span');
            if (period) {
                name.href = id ? 'detail.html?id=' + encodeURIComponent(id)
                    : 'index.html?keyword=' + encodeURIComponent(period) + '#list-title';
                name.title = id ? '查看当日观测' : '查看这个时段的天气记录';
            }
            name.textContent = label + (period ? ' ↗' : '');
            const number = document.createElement('b');
            number.textContent = value;
            item.append(name, number);
            if (coverage) {
                const detail = document.createElement('span');
                detail.textContent = '有效观测 ' + coverage;
                item.append(detail);
            }
            row.append(item);
        }
        if (note) {
            const info = document.createElement('span');
            info.textContent = note;
            row.append(info);
        }
    }

    for (const question of ['哪个月的平均气温最高？', '2024年哪天温差最大？', '2024-02-29 的天气？']) {
        const button = document.createElement('button');
        button.type = 'button';
        button.textContent = question;
        button.onclick = () => { input.value = question; updateInput(); input.focus(); };
        examples.append(button);
    }
    launcher.onclick = () => { dialog.showModal(); updateInput(); input.focus(); };
    dialog.querySelector('[data-close]').onclick = () => dialog.close();
    dialog.addEventListener('close', () => launcher.focus());
    input.addEventListener('input', updateInput);
    input.addEventListener('keydown', event => {
        if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
            event.preventDefault();
            form.requestSubmit();
        }
    });
    form.addEventListener('submit', async event => {
        event.preventDefault();
        const question = input.value.trim();
        if (busy || !question) return;
        busy = true;
        input.value = '';
        updateInput();
        examples.hidden = true;
        line('as-user', question);
        const row = line('as-answer', '查询中…');
        input.focus();
        try {
            const response = await fetch('/api/assistant/ask', {
                method:'POST', headers:{'Content-Type':'application/json'},
                body:JSON.stringify({question}), signal:AbortSignal.timeout(45000)
            });
            if (!response.ok) throw Error();
            const {data} = await response.json();
            renderAnswer(row, data);
        } catch {
            row.textContent = '请求未完成，请重试。';
            if (!input.value) input.value = question;
        } finally {
            busy = false;
            updateInput();
            if (dialog.open) row.scrollIntoView({block:row.offsetHeight > chat.parentElement.clientHeight ? 'start':'nearest'});
        }
    });
})();
