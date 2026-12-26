/* Amara fleet graph. vis-network force layout, brain-map style activity satellites. */
(() => {
    'use strict';

    const palette = {
        registry: '#8b5cf6', shop: '#14b8a6', healthy: '#22c55e',
        degraded: '#f59e0b', online: '#3b82f6', stale: '#94a3b8', unknown: '#64748b',
        activity: '#f472b6', control: '#38bdf8',
    };
    const statusColors = {
        done: '#22c55e', completed: '#22c55e', success: '#22c55e',
        failed: '#f59e0b', escalated: '#ef4444', pending: '#38bdf8',
        acked: '#a78bfa', acknowledged: '#a78bfa', running: '#38bdf8',
    };
    let current = null;
    let hooked = false;
    let scheduled = false;

    function scheduleSync() {
        if (scheduled) return;
        scheduled = true;
        requestAnimationFrame(() => { scheduled = false; sync(); });
    }

    function showMessage(root, message) {
        const element = root.querySelector('#amara-graph-message');
        if (!element) return;
        element.textContent = message;
        element.hidden = false;
    }
    function hideMessage(root) {
        const element = root.querySelector('#amara-graph-message');
        if (element) element.hidden = true;
    }

    function colorFor(node) {
        if (node.kind === 'device') return palette[node.state] || palette.unknown;
        if (node.kind === 'activity' || node.kind === 'control') return node.color || statusColors[node.status] || palette[node.kind];
        return palette[node.kind];
    }
    function escapeHtml(value) {
        return String(value).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }
    function makeNode(node) {
        const color = colorFor(node);
        const isActivity = node.kind === 'activity';
        const isControl = node.kind === 'control';
        const size = isActivity ? Math.min(15, 7 + Math.min(node.count || 1, 20) / 2)
            : isControl ? 9 : node.kind === 'registry' ? 27 : node.kind === 'shop' ? 23 : 16;
        return {
            id: node.id,
            label: String(node.label || '').slice(0, 42),
            title: escapeHtml(node.label || ''),
            shape: node.kind === 'registry' ? 'diamond' : node.kind === 'shop' ? 'hexagon'
                : isActivity ? 'triangle' : isControl ? 'diamond' : 'dot',
            size,
            color: { background: color, border: '#e2e8f0', highlight: { background: color, border: '#fff' } },
            font: { color: '#e2e8f0', size: node.kind === 'device' || isActivity || isControl ? 11 : 13, face: 'system-ui' },
            borderWidth: 1.5,
        };
    }
    function makeEdge(edge) {
        const control = edge.kind === 'control';
        const activity = edge.kind === 'activity';
        const unverified = edge.kind === 'unverified';
        return {
            from: edge.from, to: edge.to,
            color: { color: control ? '#38bdf8' : activity ? '#f472b6' : unverified ? '#64748b'
                    : edge.kind === 'registry' ? '#8b5cf6' : '#14b8a6', highlight: '#f8fafc' },
            dashes: unverified || activity,
            width: edge.kind === 'registry' ? 2 : 1.4,
            smooth: { type: 'continuous', roundness: .25 },
            arrows: { to: { enabled: true, scaleFactor: .35 } },
        };
    }

    function addField(list, label, value) {
        const row = document.createElement('div');
        const term = document.createElement('dt');
        const detail = document.createElement('dd');
        term.textContent = label;
        detail.textContent = value == null || value === '' ? 'Unknown' : String(value);
        row.append(term, detail);
        list.append(row);
    }
    function addButton(panel, label, callback) {
        const button = document.createElement('button');
        button.type = 'button';
        button.textContent = label;
        button.addEventListener('click', callback);
        panel.append(button);
    }
    function section(panel, title) {
        const heading = document.createElement('h4');
        heading.textContent = title;
        panel.append(heading);
    }
    function time(value) {
        if (!value) return 'Not recorded';
        const parsed = new Date(value);
        return isNaN(parsed.getTime()) ? String(value) : parsed.toLocaleString();
    }
    function statusBadge(state) {
        const badge = document.createElement('span');
        const key = String(state || 'unknown').toLowerCase();
        badge.className = 'amara-status-badge amara-status-' + key.replace(/[^a-z]/g, '');
        const labels = { online: 'Online', healthy: 'Healthy', degraded: 'Degraded', stale: 'Stale',
            unknown: 'Unknown', pending: 'Pending', acked: 'Acked', done: 'Done', failed: 'Failed',
            escalated: 'Escalated', running: 'Running' };
        badge.textContent = labels[key] || String(state || 'Unknown');
        return badge;
    }
    function batteryMeter(level) {
        const wrap = document.createElement('div');
        wrap.className = 'amara-battery-meter';
        const bar = document.createElement('div');
        bar.className = 'amara-battery-bar';
        const color = level == null ? '#64748b' : (level <= 20 ? '#ef4444' : (level <= 50 ? '#f59e0b' : '#22c55e'));
        bar.style.width = Math.max(0, Math.min(100, level || 0)) + '%';
        bar.style.background = color;
        wrap.append(bar);
        return wrap;
    }

    function renderIntelligence(data) {
        if (!current || current.selectedDevice !== data.deviceId) return;
        const panel = current.root.querySelector('#amara-graph-detail');
        panel.querySelector('.amara-intelligence')?.remove();
        const content = document.createElement('div');
        content.className = 'amara-intelligence';
        section(content, 'Device intelligence');
        const status = document.createElement('p');
        status.className = 'amara-intelligence-note';
        status.textContent = `Updated ${time(data.generatedAt)} · evidence from this device only`;
        content.append(status);
        const health = document.createElement('dl');
        addField(health, 'Build / phone control', `${data.build || 'Unknown'} · ${data.control == null ? 'unknown' : (data.control ? 'connected' : 'not connected')}`);
        addField(health, 'Battery', data.battery == null ? 'Unknown' : `${data.battery}%${data.charging == null ? '' : (data.charging ? ' · charging' : ' · not charging')}`);
        addField(health, 'Internet now', data.network || 'Unknown · older builds do not report this');
        addField(health, 'Heartbeats received, 24h', data.heartbeatSamples24h);
        addField(health, 'Last reported queue', data.queueSummary
            ? `${data.queueSummary.pending ?? '?'} pending · ${Object.values(data.queueSummary.by_domain ?? {}).reduce((a,b)=>a+b,0)} by domain`
            : (data.pending ?? 'Unknown'));
        addField(health, 'Last config fetch', time(data.configFetchedAt));
        addField(health, 'System access', data.systemLockout ? `LOCKED · ${data.systemLockoutReason || 'No reason recorded'}` : 'Enabled');
        content.append(health);
        section(content, 'Publishing & activity');
        const activity = document.createElement('dl');
        addField(activity, 'TikTok and YouTube posts', `${data.posts24h} in 24h · ${data.posts7d} in 7d`);
        addField(activity, 'Last TikTok or YouTube post', time(data.lastVerifiedPostAt));
        addField(activity, 'Work events, 24h', data.recentEvents24h);
        addField(activity, 'Legacy reports, 24h', data.recentReports24h);
        content.append(activity);
        const caveat = document.createElement('p');
        caveat.className = 'amara-intelligence-note';
        caveat.textContent = 'Counts cover reported activity. Views and sales require separate evidence.';
        content.append(caveat);
        section(content, 'Current shop distribution · 24h');
        const channels = document.createElement('dl');
        const routes = Object.entries(data.distribution24h || {});
        if (!routes.length) addField(channels, 'Distribution', 'No active shop evidence');
        for (const [label, row] of routes) {
            const counts = [row.dispatches ? row.verified + ' of ' + row.dispatches + ' dispatches verified' : 'No dispatch recorded'];
            if (row.uncertain) counts.push(row.uncertain + ' uncertain');
            if (row.pending) counts.push(row.pending + ' awaiting result');
            if (row.claimsOnly) counts.push(row.claimsOnly + ' claimed only');
            if (row.unpaired) counts.push(row.unpaired + ' results without dispatch in window');
            if (row.setup) counts.push(row.setup);
            addField(channels, label, counts.join(' · '));
        }
        content.append(channels);
        const note = document.createElement('p');
        note.className = 'amara-intelligence-note';
        note.textContent = 'Uncertain posts may be live. Check the original before taking action. Setup observations expire after six hours.';
        content.append(note);
        section(content, 'Remote work control');
        const command = document.createElement('select');
        [['pause_work', 'Pause Amara work'], ['resume_work', 'Resume Amara work'], ['system_lockout', 'System lockout / ban'], ['system_unlock', 'Unlock system lockout']].forEach(([value, label]) => {
            const option = document.createElement('option'); option.value = value; option.textContent = label; command.append(option);
        });
        command.className = 'amara-command-select';
        const reason = document.createElement('input');
        reason.type = 'text'; reason.maxLength = 240; reason.placeholder = 'Lockout reason (required for ban)'; reason.className = 'amara-command-select';
        const send = document.createElement('button');
        send.type = 'button'; send.textContent = 'Queue command';
        send.addEventListener('click', () => current.root.dispatchEvent(new CustomEvent('amara-graph-command', { bubbles: true, detail: { command: command.value, reason: reason.value } })));
        content.append(command, reason, send);
        section(content, 'Recent timeline');
        const timeline = document.createElement('ol');
        timeline.className = 'amara-timeline';
        if (!data.timeline.length) {
            const empty = document.createElement('li');
            empty.textContent = 'No work evidence or activity reports received.';
            timeline.append(empty);
        }
        data.timeline.forEach(item => {
            const row = document.createElement('li');
            const strong = document.createElement('strong'); strong.textContent = item.title;
            const detail = document.createElement('span'); detail.textContent = `${item.detail} · ${time(item.at)} · ${item.source}`;
            row.append(strong, detail); timeline.append(row);
        });
        content.append(timeline);
        panel.append(content);
    }

    function showDetail(state, id) {
        const node = state.nodeById.get(id);
        const panel = state.root.querySelector('#amara-graph-detail');
        panel.replaceChildren();
        if (!node) { panel.hidden = true; return; }
        panel.hidden = false;

        // "Nodes inside nodes": clicking a work group zooms to its children and
        // lists them, while keeping the work group's own detail visible.
        let childHint = null;
        if (node.kind === 'activity' && !node.trace) {
            const children = state.data.edges.filter(e => e.from === id).map(e => state.nodeById.get(e.to)).filter(Boolean);
            if (children.length) {
                state.network.focus(id, { scale: 1.2, animation: { duration: 300 } });
                childHint = children;
            }
        }

        const kind = document.createElement('p');
        kind.className = 'kind';
        kind.textContent = node.kind === 'registry' ? 'Registry' : node.kind === 'shop' ? 'Shop node'
            : node.kind === 'activity' ? 'Work activity' : node.kind === 'control' ? 'Command' : 'Amara worker';
        const title = document.createElement('h3');
        title.textContent = node.label;
        const list = document.createElement('dl');
        panel.append(kind, title, list);

        if (node.deviceId && (node.kind === 'activity' || node.kind === 'control')) {
            state.selectedDevice = node.deviceId;
            addField(list, 'Count', node.count);
            const statusRow = document.createElement('div');
            const term = document.createElement('dt'); term.textContent = 'Status';
            const detail = document.createElement('dd'); detail.append(statusBadge(node.status));
            statusRow.append(term, detail); list.append(statusRow);
            addField(list, 'Last seen', time(node.at));
            addField(list, 'Meaning', node.detail);
            addButton(panel, 'Open this device', () => {
                state.root.dispatchEvent(new CustomEvent('amara-graph-device', { bubbles: true, detail: { id: node.deviceId, tab: 'unified' } }));
            });
        } else if (node.kind === 'device') {
            state.selectedDevice = node.deviceId;
            addField(list, 'Device ID', node.deviceKey);
            const reportingRow = document.createElement('div');
            const reportingTerm = document.createElement('dt'); reportingTerm.textContent = 'Reporting';
            const reportingDetail = document.createElement('dd'); reportingDetail.append(statusBadge(node.state));
            reportingRow.append(reportingTerm, reportingDetail); list.append(reportingRow);
            addField(list, 'Last heartbeat', node.lastSeen ? time(node.lastSeen) : 'Never reported');
            const batteryRow = document.createElement('div');
            const batteryTerm = document.createElement('dt'); batteryTerm.textContent = 'Battery';
            const batteryDetail = document.createElement('dd');
            if (node.battery != null) { batteryDetail.append(`${node.battery}%`); batteryDetail.append(batteryMeter(node.battery)); }
            else batteryDetail.textContent = 'Unknown';
            batteryRow.append(batteryTerm, batteryDetail); list.append(batteryRow);
            addField(list, 'Last reported queue', node.pending);
            [['Unified activity', 'unified'], ['Command queue', 'queue'], ['Work evidence', 'events'], ['Health history', 'health']]
                .forEach(([label, tab]) => addButton(panel, label, () => state.root.dispatchEvent(new CustomEvent('amara-graph-device', { bubbles: true, detail: { id: node.deviceId, tab } }))));
            const loading = document.createElement('p');
            loading.className = 'amara-intelligence-note';
            loading.textContent = 'Loading device intelligence…';
            panel.append(loading);
            state.root.dispatchEvent(new CustomEvent('amara-graph-inspect', { bubbles: true, detail: { id: node.deviceId } }));
        } else if (node.kind === 'shop') {
            state.selectedDevice = null;
            addField(list, 'Shop identity', node.scope === 'unverified' ? 'Unverified' : node.scope);
            addField(list, 'Association', node.verified ? 'Latest Terminal observation' : 'No verified shop observation');
            addButton(panel, 'Filter to this shop', () => state.root.dispatchEvent(new CustomEvent('amara-graph-shop', { bubbles: true, detail: { scope: node.scope } })));
        } else {
            state.selectedDevice = null;
            addField(list, 'Meaning', node.detail);
            addField(list, 'Workers in view', state.data.shownWorkers);
            if (state.data.activityNodes) addField(list, 'Activity nodes', state.data.activityNodes);
            if (state.data.commandNodes) addField(list, 'Command nodes', state.data.commandNodes);
        }

        const neighbors = state.data.edges
            .filter(edge => edge.from === id || edge.to === id)
            .slice(0, 12)
            .map(edge => state.nodeById.get(edge.from === id ? edge.to : edge.from))
            .filter(Boolean);
        if (childHint && childHint.length) {
            const heading = document.createElement('p');
            heading.className = 'kind';
            heading.textContent = `Inside this work (${childHint.length})`;
            panel.append(heading);
            childHint.forEach(child => addButton(panel, child.label, () => focusNode(state, child.id)));
        }
        if (neighbors.length) {
            const heading = document.createElement('p');
            heading.className = 'kind';
            heading.textContent = `Connected nodes (${neighbors.length}${state.data.edges.length > 12 ? '+' : ''})`;
            panel.append(heading);
            neighbors.forEach(neighbor => addButton(panel, neighbor.label, () => focusNode(state, neighbor.id)));
        }
    }
    function focusNode(state, id) {
        state.network.selectNodes([id]);
        state.network.focus(id, { scale: 1.4, animation: { duration: 300, easingFunction: 'easeInOutQuad' } });
        showDetail(state, id);
    }
    function applySearch(state) {
        const query = state.root.querySelector('#amara-graph-search').value.trim().toLowerCase();
        const kind = state.root.querySelector('#amara-graph-kind').value;
        let matches = 0;
        state.data.nodes.forEach(node => {
            const hay = `${node.label || ''} ${node.deviceKey || ''} ${node.scope || ''} ${node.detail || ''} ${node.status || ''}`.toLowerCase();
            const matched = (!query || hay.includes(query)) && (kind === 'all' || node.kind === kind);
            if (matched) matches++;
            const color = matched ? colorFor(node) : '#334155';
            state.nodes.update({ id: node.id, color: { background: color, border: matched ? '#e2e8f0' : '#475569' },
                font: { color: matched ? '#e2e8f0' : '#64748b' } });
        });
        const extras = state.data.activityNodes || state.data.commandNodes
            ? ` · ${state.data.activityNodes || 0} activity · ${state.data.commandNodes || 0} commands` : '';
        state.root.querySelector('#amara-graph-counts').textContent =
            `${state.data.shownWorkers}/${state.data.totalWorkers} workers · ${state.data.shopCount} shops · ${state.data.edges.length} links${extras}${query || kind !== 'all' ? ` · ${matches} matching` : ''}`;
    }
    function bindControls(root) {
        root.addEventListener('input', e => { if (e.target.id === 'amara-graph-search' && current?.root === root) applySearch(current); });
        root.addEventListener('change', e => { if (e.target.id === 'amara-graph-kind' && current?.root === root) applySearch(current); });
        root.addEventListener('click', e => {
            const action = e.target.closest('[data-graph-action]')?.dataset.graphAction;
            if (!action || current?.root !== root) return;
            if (action === 'fit') current.network.fit({ animation: { duration: 250 } });
            if (action === 'zoom-in') current.network.moveTo({ scale: current.network.getScale() * 1.25 });
            if (action === 'zoom-out') current.network.moveTo({ scale: current.network.getScale() / 1.25 });
        });
        root.querySelector('#amara-graph-search').addEventListener('keydown', e => {
            if (e.key !== 'Enter' || current?.root !== root) return;
            e.preventDefault();
            const query = e.target.value.trim().toLowerCase();
            const match = current.data.nodes.find(n => `${n.label || ''} ${n.deviceKey || ''}`.toLowerCase().includes(query));
            if (match) focusNode(current, match.id);
        });
    }
    function bindKeyboardShortcuts(root) {
        document.addEventListener('keydown', event => {
            if (current?.root !== root || event.target.matches('input, textarea, select')) return;
            const graphRoot = root.closest('[x-data]');
            if (!graphRoot) return;
            const mode = graphRoot.__x?.$data?.mode;
            if (event.key === 'g' || event.key === 'G') { if (mode !== undefined) graphRoot.__x.$data.mode = 'graph'; }
            else if (event.key === 'l' || event.key === 'L') { if (mode !== undefined) graphRoot.__x.$data.mode = 'list'; }
            else if (event.key === '/') { event.preventDefault(); root.querySelector('#amara-graph-search')?.focus(); }
            else if (event.key === 'Escape') {
                const detail = root.querySelector('#amara-graph-detail');
                if (detail && !detail.hidden) { detail.hidden = true; if (current) current.selectedDevice = null; }
            } else if (event.key === 'f' || event.key === 'F') current?.network?.fit({ animation: { duration: 250 } });
        });
    }

    function sync() {
        const root = document.getElementById('amara-brain-graph');
        if (!root) {
            current?.resizeObserver?.disconnect();
            if (current?.network) current.network.destroy();
            current = null;
            return;
        }
        if (!root.dataset.controlsBound) { bindControls(root); bindKeyboardShortcuts(root); root.dataset.controlsBound = '1'; }
        const raw = root.querySelector('#amara-brain-graph-data')?.textContent || '';
        if (current?.root === root && current.raw === raw) return;
        current?.resizeObserver?.disconnect();
        if (current?.network) current.network.destroy();
        current = null;
        const detail = root.querySelector('#amara-graph-detail');
        detail.replaceChildren(); detail.hidden = true;

        let data;
        try { data = JSON.parse(raw); } catch (_) { showMessage(root, 'Graph data could not be read. Use List to inspect devices.'); return; }
        if (!window.vis?.Network || !window.vis?.DataSet) {
            // Deferred scripts can execute before vis finishes initialising.
            // Retry briefly instead of being stuck on "Loading graph…" forever.
            if (!root.dataset.visRetries) root.dataset.visRetries = '0';
            const retries = parseInt(root.dataset.visRetries, 10);
            if (retries < 20) {
                root.dataset.visRetries = String(retries + 1);
                setTimeout(scheduleSync, 150);
            } else {
                showMessage(root, 'Graph library is unavailable. Use List to inspect devices.');
            }
            return;
        }
        root.dataset.visRetries = '0';
        // A device brain always has nodes even when shownWorkers is absent.
        if (!data.nodes || !data.nodes.length) {
            showMessage(root, 'No workers match these filters. Clear the search or choose another shop.');
            root.querySelector('#amara-graph-counts').textContent = '0 matching workers';
            return;
        }
        hideMessage(root);
        const nodes = new vis.DataSet(data.nodes.map(makeNode));
        const edges = new vis.DataSet(data.edges.map(makeEdge));
        const network = new vis.Network(root.querySelector('#amara-graph-canvas'), { nodes, edges }, {
            physics: { solver: 'forceAtlas2Based', forceAtlas2Based: { gravitationalConstant: -55,
                centralGravity: .008, springLength: 155, springConstant: .025, damping: .45 },
                stabilization: { iterations: 120, updateInterval: 30 } },
            interaction: { hover: true, navigationButtons: false, keyboard: true, tooltipDelay: 150 },
            edges: { smooth: { type: 'continuous' } },
            nodes: { borderWidthSelected: 3 },
        });
        current = { root, raw, data, nodes, edges, network, nodeById: new Map(data.nodes.map(n => [n.id, n])) };
        root.dataset.graphBound = '1';
        root.dataset.visRetries = '0';
        network.on('click', p => {
            if (p.nodes.length) showDetail(current, p.nodes[0]);
            else root.querySelector('#amara-graph-detail').hidden = true;
        });
        network.on('doubleClick', p => { if (p.nodes.length) focusNode(current, p.nodes[0]); });
        network.once('stabilizationIterationsDone', () => {
            network.setOptions({ physics: false });
            network.fit({ animation: { duration: 250 } });
        });
        applySearch(current);
        if (window.ResizeObserver) {
            current.resizeObserver = new ResizeObserver(() => network.redraw());
            current.resizeObserver.observe(root);
        }
    }
    function hookLivewire() {
        if (hooked || !window.Livewire?.hook) return;
        hooked = true;
        window.Livewire.hook('morph.updated', scheduleSync);
    }
    document.addEventListener('livewire:init', () => { hookLivewire(); scheduleSync(); });
    window.addEventListener('amara-intelligence-ready', e => { if (e.detail?.intelligence) renderIntelligence(e.detail.intelligence); });
    document.addEventListener('livewire:navigated', scheduleSync);
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', () => { hookLivewire(); scheduleSync(); });
    else { hookLivewire(); scheduleSync(); }
    // Last-resort safety net: if Livewire mounts the graph after all one-shot
    // events fired (or its hook API loaded late), poll until a graph is bound.
    // Stops as soon as a canvas exists; no ongoing cost.
    let safetyTicks = 0;
    const safety = setInterval(() => {
        const root = document.getElementById('amara-brain-graph');
        if (root && root.querySelector('#amara-graph-canvas') && !root.dataset.graphBound) {
            scheduleSync();
        }
        if (++safetyTicks > 80 || (root && root.dataset.graphBound)) clearInterval(safety);
    }, 250);
})();
