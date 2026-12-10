(() => {
    const panel = document.getElementById('month-compare');
    const form = document.getElementById('months-form');
    const output = document.getElementById('month-results');
    const status = document.getElementById('compare-status');
    let active;
    let initialized = false;
    function node(tag, text) {
        const item = document.createElement(tag);
        item.textContent = text;
        return item;
    }
    function value(number) { return number == null ? '缺测' : number.toFixed(1) + ' ℃'; }
    function monthCard(month, min, max) {
        const card = document.createElement('article');
        card.append(node('h3', month.month), node('p', '月均温 ' + value(month.meanC)));
        if (month.meanC != null) {
            const bar = document.createElement('meter');
            bar.min = min; bar.max = max; bar.value = month.meanC;
            bar.setAttribute('aria-label', month.month + ' 月平均气温，摄氏度');
            card.append(bar);
        }
        card.append(node('p', '日均温有效 ' + month.validDays + ' / ' + month.calendarDays + ' 天'),
            node('p', '当月最高 ' + value(month.highestC)));
        for (const day of month.peakDays) {
            const link = node('a', day.date);
            link.href = 'detail.html?id=' + encodeURIComponent(day.id);
            card.append(link);
        }
        return card;
    }
    async function compare() {
        if (active) active.abort();
        const request = new AbortController();
        active = request;
        status.textContent = '正在查询…';
        output.replaceChildren();
        try {
            const query = new URLSearchParams(new FormData(form));
            const response = await fetch('/api/weather/month-comparison?' + query, {signal: request.signal});
            const body = await response.json();
            if (!response.ok) throw Error(body.message || '查询失败');
            if (active !== request) return;
            const {first, second, differenceC} = body.data;
            const min = Math.min(0, first.meanC ?? 0, second.meanC ?? 0);
            const max = Math.max(40, first.meanC ?? 0, second.meanC ?? 0);
            output.append(monthCard(first,min,max), monthCard(second,min,max));
            if (differenceC == null) status.textContent = '有月份缺少日均温，无法计算温差。';
            else if (differenceC === 0) status.textContent = '两个月的月均温相同（精确到 0.1 ℃）。';
            else status.textContent = (differenceC > 0 ? first.month : second.month) + ' 的月均温高 ' + value(Math.abs(differenceC));
        } catch (err) {
            if (!request.signal.aborted) status.textContent = err.message + '，请重新对比。';
        }
    }
    form.addEventListener('submit', event => { event.preventDefault(); compare(); });
    panel.addEventListener('toggle', () => {
        if (panel.open && !initialized) { initialized = true; compare(); }
    });
})();
