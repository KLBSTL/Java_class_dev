(() => {
    const launcher = document.createElement('button');
    launcher.type = 'button';
    launcher.className = 'assistant-launcher';
    launcher.textContent = '天气助手';
    launcher.setAttribute('aria-haspopup', 'dialog');
    const dialog = document.createElement('dialog');
    dialog.className = 'weather-assistant';
    dialog.setAttribute('aria-labelledby', 'assistant-title');
    dialog.innerHTML = `
        <header><div><small>香港天文台总站 · 2020–2024</small><h2 id="assistant-title">天气助手</h2></div>
            <button type="button" data-close aria-label="关闭天气助手">关闭</button></header>
        <div class="as-body">
            <p>可以查一天的观测、比较两个月的气温，或询问收藏方法。每次提问请写明日期。</p>
            <div class="as-examples" aria-label="示例问题"></div>
            <div class="as-chat" role="log" aria-live="polite" aria-label="问答记录"></div>
        </div>
        <form><label for="as-input">你的问题</label>
            <textarea id="as-input" rows="2" maxlength="300" placeholder="例如：2024年2月29日的气温和湿度是多少？" required></textarea>
            <div class="as-send"><small>开启模型时，问题会发送至课程 DeepSeek 服务。</small><button class="btn primary">发送</button></div>
        </form>`;
    document.body.append(launcher, dialog);
    const form = dialog.querySelector('form');
    const input = dialog.querySelector('textarea');
    const chat = dialog.querySelector('.as-chat');
    const examples = dialog.querySelector('.as-examples');
    let busy = false;
    function line(label, text) {
        const row = document.createElement('div');
        const name = document.createElement('strong');
        name.textContent = label;
        const p = document.createElement('p');
        p.textContent = text;
        row.append(name,p); chat.append(row);
        while (chat.children.length > 20) chat.firstElementChild.remove();
        row.scrollIntoView({block:'nearest'});
        return row;
    }
    for (const question of ['2024-02-29 的天气？','2023年7月和2024年7月哪个更热？','怎么收藏记录？']) {
        const button = document.createElement('button');
        button.type = 'button';
        button.textContent = question;
        button.onclick = () => { input.value = question; input.focus(); };
        examples.append(button);
    }
    launcher.onclick = () => { dialog.showModal(); input.focus(); };
    dialog.querySelector('[data-close]').onclick = () => dialog.close();
    dialog.addEventListener('close', () => launcher.focus());
    form.addEventListener('submit', async event => {
        event.preventDefault();
        const question = input.value.trim();
        if (busy || !question) return;
        busy = true;
        const submit = form.querySelector('button');
        submit.disabled = true;
        input.value = '';
        line('你', question);
        const row = line('天气助手','正在查询…');
        const p = row.querySelector('p');
        try {
            const response = await fetch('/api/assistant/ask',{method:'POST', headers:{'Content-Type':'application/json'},
                body:JSON.stringify({question}), signal:AbortSignal.timeout(45000)});
            if (!response.ok) throw Error('助手暂时无法响应，请重试。');
            const {data} = await response.json();
            row.querySelector('strong').textContent = '天气助手 · ' + data.mode;
            p.textContent = data.text;
            for (const record of data.records) {
                const a = document.createElement('a');
                a.href = 'detail.html?id=' + encodeURIComponent(record.id);
                a.textContent = record.date + ' 原始观测';
                row.append(a);
            }
        } catch {
            p.textContent = '请求未完成，可重新发送。';
            if (!input.value) input.value = question;
        } finally {
            submit.disabled = false; busy = false;
            if (dialog.open) row.scrollIntoView({block:'nearest'});
        }
    });
})();
