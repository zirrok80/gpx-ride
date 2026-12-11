(() => {
    const surface = document.getElementById('chart');
    let chart;
    let selected = -1;

    function timeLabel(milliseconds) {
        const seconds = Math.floor(milliseconds / 1000);
        const pad = (value) => String(value).padStart(2, '0');
        if (seconds >= 3600) return `${Math.floor(seconds / 3600)}:${pad(Math.floor(seconds / 60) % 60)}:${pad(seconds % 60)}`;
        return `${Math.floor(seconds / 60)}:${pad(seconds % 60)}`;
    }

    function gradient(color, active) {
        return new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: active ? color : `${color}e6` },
            { offset: 1, color: `${color}${active ? 'a6' : '55'}` }
        ]);
    }

    window.selectDistributionBar = (index) => {
        if (!chart || index === selected) return;
        chart.dispatchAction({ type: 'select', seriesIndex: 0, dataIndex: index });
        selected = index;
    };

    window.renderDistribution = (data) => {
        const { width, height, left, right, top, bottom } = data;
        if (!chart) chart = echarts.init(surface, null, { renderer: 'canvas', width, height });
        else chart.resize({ width, height });

        const plotWidth = width - left - right;
        const baseline = height - bottom;
        const x = (value) => left + (value - data.start) * plotWidth / (data.end - data.start);
        selected = data.selected;

        const axisLabel = { color: data.axisColor, fontSize: data.fontSize, fontFamily: 'sans-serif' };
        const times = [];
        for (let time = 0; time <= data.maxTime; time += data.tickTime) times.push(time);

        const bars = data.times.map((time, index) => {
            const color = data.accents[index];
            return {
                value: [data.start + (index + 0.5) * data.barSize, time],
                selected: index === selected,
                itemStyle: { color: gradient(color, false) },
                select: { itemStyle: { color: gradient(color, true) } }
            };
        });
        const zones = data.bands.flatMap(([lower, color], index) => {
            const from = Math.max(data.start, lower);
            const to = Math.min(data.end, data.bands[index + 1]?.[0] ?? data.end);
            if (from >= to) return [];
            return [{
                type: 'rect', z: 3, silent: true,
                shape: { x: x(from), y: baseline + 2, width: x(to) - x(from), height: 3 },
                style: { fill: `${color}b8` }
            }];
        });
        chart.setOption({
            animation: false,
            backgroundColor: 'transparent',
            grid: { left, right, top, bottom, outerBoundsMode: 'none' },
            graphic: zones,
            xAxis: {
                type: 'value', min: data.start, max: data.end, containShape: false,
                axisLine: { lineStyle: { color: data.gridColor } },
                axisTick: { show: false }, splitLine: { show: false },
                axisLabel: {
                    ...axisLabel, margin: 9, customValues: data.ticks, alignMinLabel: 'left', alignMaxLabel: 'right',
                    formatter: (value) => value === data.end ? `${value} ${data.unit}` : String(value)
                }
            },
            yAxis: {
                type: 'value', min: 0, max: data.maxTime, interval: data.tickTime, containShape: false,
                axisLine: { show: false }, axisTick: { show: false },
                axisLabel: { ...axisLabel, margin: 5, customValues: times, formatter: timeLabel },
                splitLine: {
                    showMaxLine: times[times.length - 1] === data.maxTime,
                    lineStyle: { color: data.gridColor, type: 'dashed' }
                }
            },
            series: [{
                type: 'bar', z: 2, data: bars, encode: { x: 0, y: 1 },
                silent: true, selectedMode: 'single', emphasis: { disabled: true },
                barWidth: data.barWidth,
                itemStyle: { borderRadius: [3, 3, 0, 0] },
                select: { itemStyle: { borderWidth: 0 } }
            }]
        }, { notMerge: true });
        return true;
    };
})();
