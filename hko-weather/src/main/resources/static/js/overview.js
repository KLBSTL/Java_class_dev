(() => {
    'use strict';
    const byId = id => document.getElementById(id);
    const content = byId('sky-content');
    const state = byId('sky-state');
    const strip = byId('day-strip');
    const canvas = byId('temperature-chart');
    const series = [
        {field: 'maxtC', color: '#a34a16', dash: []},
        {field: 'tempC', color: '#164e9e', dash: []},
        {field: 'mintC', color: '#137888', dash: [4, 3]}
    ];
    const weekday = new Intl.DateTimeFormat('zh-CN', {weekday: 'short', timeZone: 'UTC'});
    let days = [];
    let selected = 0;

    function display(value, unit = '') {
        return value == null ? '—' : Number(value).toFixed(1) + unit;
    }

    function draw() {
        if (!days.length || content.hidden) return;
        const width = canvas.clientWidth;
        const height = canvas.clientHeight;
        if (!width || !height) return;
        const ratio = window.devicePixelRatio || 1;
        canvas.width = Math.round(width * ratio);
        canvas.height = Math.round(height * ratio);
        const ctx = canvas.getContext('2d');
        if (!ctx) return;
        ctx.scale(ratio, ratio);
        const values = days.flatMap(day => series.map(line => day[line.field])).filter(Number.isFinite);
        ctx.font = '12px "Segoe UI", sans-serif';
        ctx.fillStyle = '#344963';
        if (!values.length) {
            ctx.fillText('本组日期缺少气温观测', 10, height / 2);
            return;
        }

        const step = Math.max(2, Math.ceil((Math.max(...values) - Math.min(...values)) / 6) * 2);
        const min = Math.floor(Math.min(...values) / step) * step;
        const max = Math.max(min + step, Math.ceil(Math.max(...values) / step) * step);
        const left = 34, right = width - 18, top = 13, bottom = height - 27;
        const dates = days.map(day => Date.parse(day.obsDate));
        const x = i => dates.length === 1 ? (left + right) / 2 :
            left + (right - left) * (dates[i] - dates[0]) / (dates[dates.length - 1] - dates[0]);
        const y = value => bottom - (bottom - top) * (value - min) / (max - min);

        ctx.textAlign = 'right';
        for (let tick = min; tick <= max; tick += step) {
            ctx.fillText(tick + '°', left - 7, y(tick) + 4);
            ctx.beginPath();
            ctx.strokeStyle = '#c9dce8';
            ctx.moveTo(left, y(tick));
            ctx.lineTo(right, y(tick));
            ctx.stroke();
        }
        ctx.strokeStyle = '#71889d';
        ctx.setLineDash([2, 4]);
        ctx.beginPath();
        ctx.moveTo(x(selected), top);
        ctx.lineTo(x(selected), bottom);
        ctx.stroke();
        ctx.textAlign = 'center';
        const labelEvery = width < 420 ? 3 : 2;
        days.forEach((day, i) => {
            if (i === days.length - 1 || (i % labelEvery === 0 && (days.length - 1 - i) >= labelEvery)) {
                ctx.fillText(day.obsDate.slice(5), x(i), height - 5);
            }
        });
        for (const line of series) {
            ctx.beginPath();
            ctx.strokeStyle = line.color;
            ctx.lineWidth = 2;
            ctx.setLineDash(line.dash);
            let connected = false;
            days.forEach((day, i) => {
                const value = day[line.field];
                if (!Number.isFinite(value)) { connected = false; return; }
                if (connected && dates[i] - dates[i - 1] === 86400000) ctx.lineTo(x(i), y(value));
                else ctx.moveTo(x(i), y(value));
                connected = true;
            });
            ctx.stroke();
            ctx.setLineDash([]);
            for (const [i, day] of days.entries()) {
                if (!Number.isFinite(day[line.field])) continue;
                ctx.beginPath();
                ctx.fillStyle = line.color;
                ctx.arc(x(i), y(day[line.field]), i === selected ? 4.2 : 2.4, 0, Math.PI * 2);
                ctx.fill();
            }
        }
    }

    function selectDay(index) {
        selected = index;
        const day = days[index];
        byId('reading-date').textContent = day.obsDate + ' · ' + weekday.format(Date.parse(day.obsDate));
        byId('reading-temp').textContent = display(day.tempC);
        byId('reading-humidity').textContent = display(day.rhPct, ' %');
        byId('reading-pressure').textContent = display(day.mslpHpa, ' hPa');
        byId('reading-link').href = 'detail.html?id=' + encodeURIComponent(day.id);
        Array.from(strip.children).forEach((button, i) => button.setAttribute('aria-pressed', String(i === index)));
        draw();
    }

    function showRecords(records) {
        days = records.slice(0, 7).sort((a, b) => a.obsDate.localeCompare(b.obsDate));
        byId('trend-period').textContent = days[0].obsDate.slice(5) + ' — ' + days[days.length - 1].obsDate.slice(5);
        strip.replaceChildren();
        for (const [index, day] of days.entries()) {
            const button = document.createElement('button');
            button.type = 'button';
            button.setAttribute('aria-label', '选择 ' + day.obsDate + ' 的观测');
            const label = document.createElement('span');
            label.textContent = weekday.format(Date.parse(day.obsDate));
            const date = document.createElement('strong');
            date.textContent = day.obsDate.slice(5).replace('-', '/');
            const range = document.createElement('small');
            range.textContent = display(day.maxtC, '°') + ' / ' + display(day.mintC, '°');
            button.append(label, date, range);
            button.addEventListener('click', () => selectDay(index));
            strip.appendChild(button);
        }
        state.hidden = true;
        content.hidden = false;
        selectDay(days.findIndex(day => day.id === records[0].id));
        const button = strip.children[selected];
        strip.scrollLeft = Math.max(0, button.offsetLeft - (strip.clientWidth - button.offsetWidth) / 2);
    }

    function showState(kind) {
        days = [];
        content.hidden = true;
        state.hidden = false;
        state.textContent = {loading:'正在读取逐日观测…', empty:'当前查询没有观测记录。', error:'暂时无法读取观测，请在天气记录中重试。'}[kind];
    }

    new ResizeObserver(draw).observe(canvas);
    window.HkoOverview = {showState, showRecords};
})();
