const TabAnalytics = {
  data: null,

  CHART_DEFS: {
    cashflow: {
      stageId: 'ax-chart-cashflow',
      money: true,
      aName: 'Deposits',
      bName: 'Withdrawals',
      aColor: '#2EE6A8',
      bColor: '#FF2A44',
      aria: 'Cashflow over the last seven days: deposits versus withdrawals.'
    },
    rooms: {
      stageId: 'ax-chart-rooms',
      money: false,
      aName: 'Created',
      bName: 'Completed',
      aColor: '#DCE6F2',
      bColor: '#58C7FF',
      aria: 'Room velocity over the last seven days: rooms created versus completed.'
    }
  },

  _chartsRendered: false,
  _chartSig: '',
  _chartTimer: null,
  _refreshCharts: false,
  _resizeObserver: null,
  _resizeTimer: null,
  _lastGridW: 0,
  _docDismissBound: false,

  async load() {
    const seq = ArenaCore.beginLoad('analytics');
    const isRefresh = !!this.data;
    this._setEngine('sync');
    try {
      const res = await ArenaCore.api('/analytics');
      if (!ArenaCore.isCurrentLoad('analytics', seq)) return;
      if (!res || !res.success) throw new Error('Analytics payload rejected');
      this.data = res;
      this._setEngine('live');
      this.render(isRefresh);
    } catch (err) {
      if (!ArenaCore.isCurrentLoad('analytics', seq)) return;
      this._setEngine('error');
      ArenaCore.toast('Failed loading analytics: ' + (err && err.message ? err.message : 'unknown error'), 'error');
    }
  },

  render(isRefresh) {
    if (!this.data) return;
    const force = !!isRefresh;
    const active = this.data.active || {};
    const total = this.data.total || {};

    const activeUsers = this._num(active.active_users);
    const activeRooms = this._num(active.active_rooms);
    const joined = this._num(active.current_room_joined_players);
    const totalUsers = this._num(total.total_users);
    const totalRooms = this._num(total.total_rooms);
    const depositsCount = this._num(total.deposits_count);
    const depositsVal = this._num(total.deposits_total_val);
    const withdrawalsCount = this._num(total.withdrawals_count);
    const withdrawalsVal = this._num(total.withdrawals_total_val);
    const netFloat = this._num(total.platform_net_float);

    this._count('stat-active-users', activeUsers, force);
    this._count('stat-joined-players', joined, force);
    this._count('stat-platform-float', netFloat, force);
    this._count('stat-deposits-val', depositsVal, force);
    this._count('stat-withdrawals-val', withdrawalsVal, force);
    this._count('stat-active-rooms', activeRooms, force);
    this._count('stat-total-users', totalUsers, force);
    this._count('stat-total-rooms', totalRooms, force);

    const floatEl = document.getElementById('stat-platform-float');
    if (floatEl) floatEl.classList.toggle('is-negative', netFloat < 0);

    if (totalUsers > 0) {
      const share = (activeUsers / totalUsers) * 100;
      this._setText('ax-active-context', share.toFixed(1) + '% OF ' + this._fmtNumber(totalUsers, 0) + ' ACCOUNTS');
    } else {
      this._setText('ax-active-context', 'NO ACCOUNTS REGISTERED');
    }

    this._setText(
      'ax-joined-context',
      activeRooms > 0 ? (joined / activeRooms).toFixed(1) + ' AVG / ACTIVE ROOM' : 'NO LIVE ROOMS'
    );

    if (depositsVal > 0) {
      const margin = (netFloat / depositsVal) * 100;
      this._setText(
        'ax-float-context',
        (netFloat >= 0 ? 'POSITIVE' : 'NEGATIVE') + ' // ' + Math.abs(margin).toFixed(1) + '% MARGIN'
      );
    } else if (withdrawalsVal > 0) {
      this._setText('ax-float-context', 'OUTFLOW ONLY // NO DEPOSITS');
    } else {
      this._setText('ax-float-context', 'NO SETTLED FLOW');
    }

    this._setText(
      'stat-deposits-count',
      depositsCount > 0
        ? this._fmtNumber(depositsCount, 0) + ' CLEARED // AVG ' + this._fmtMoney(depositsVal / depositsCount)
        : '0 CLEARED ORDERS'
    );

    this._setText(
      'stat-withdrawals-count',
      withdrawalsCount > 0
        ? this._fmtNumber(withdrawalsCount, 0) + ' PAID // AVG ' + this._fmtMoney(withdrawalsVal / withdrawalsCount)
        : '0 PAID ORDERS'
    );

    const cats = Array.isArray(active.active_categories)
      ? active.active_categories.filter((c) => c != null && String(c).trim() !== '')
      : [];
    const catList = document.getElementById('active-categories-list');
    if (catList) {
      catList.innerHTML = cats.length
        ? cats.map((c) => '<span class="ax-chip">' + this._esc(this._prettyMode(c)) + '</span>').join('')
        : '<span class="ax-chip ax-chip--idle">NO LIVE FORMATS</span>';
    }
    this._setText('ax-formats-count', String(cats.length).padStart(2, '0'));

    const stamp = new Date().toLocaleTimeString('en-GB', { hour12: false });
    this._setText('ax-last-sync', stamp);
    this._setText('ax-footline-stamp', stamp);

    if (force) this._refreshCharts = true;
    this.renderCharts();
  },

  _setEngine(mode) {
    const el = document.getElementById('ax-engine-live');
    const state = document.getElementById('ax-engine-state');
    if (!el) return;
    el.classList.toggle('is-offline', mode === 'error');
    el.classList.toggle('is-syncing', mode === 'sync');
    if (state) {
      state.textContent = mode === 'error' ? 'ENGINE LINK LOST' : mode === 'sync' ? 'SYNCING FEED' : 'ENGINE LIVE';
    }
  },

  _count(id, target, forceRestart) {
    const el = document.getElementById(id);
    if (!el) return;
    const value = this._num(target);
    const prevAttr = el.getAttribute('data-ax-value');
    let from = Number.isFinite(el._axCurrent)
      ? el._axCurrent
      : prevAttr == null
        ? 0
        : this._num(prevAttr);
    // On a manual refresh the KPI strip should visibly re-count even when
    // the engine returns identical numbers.
    if (forceRestart && Math.abs(value - from) < 0.005) from = 0;

    el.setAttribute('data-ax-value', String(value));
    const decimals = Math.abs(value - Math.round(value)) > 0.005 ? 2 : 0;
    const format = (v) => this._fmtNumber(v, decimals);

    if (el._axRaf) {
      cancelAnimationFrame(el._axRaf);
      el._axRaf = null;
    }

    if (this._motionOff() || Math.abs(value - from) < 0.005) {
      el._axCurrent = value;
      el.textContent = format(value);
      return;
    }

    const start = performance.now();
    const duration = 850;
    const tick = (now) => {
      const t = Math.min(1, (now - start) / duration);
      const eased = 1 - Math.pow(1 - t, 3);
      const current = from + (value - from) * eased;
      el._axCurrent = current;
      el.textContent = format(current);
      if (t < 1) {
        el._axRaf = requestAnimationFrame(tick);
      } else {
        el._axRaf = null;
        el._axCurrent = value;
        el.textContent = format(value);
      }
    };
    el._axRaf = requestAnimationFrame(tick);
  },

  _num(value) {
    const n = Number(value);
    return Number.isFinite(n) ? n : 0;
  },

  _fmtNumber(value, decimals) {
    const v = this._num(value);
    const d = decimals == null ? 0 : decimals;
    const safe = d === 0 ? Math.round(v) : v;
    return safe.toLocaleString('en-IN', {
      minimumFractionDigits: d,
      maximumFractionDigits: d
    });
  },

  _fmtMoney(value) {
    const v = this._num(value);
    const decimals = Math.abs(v - Math.round(v)) > 0.005 ? 2 : 0;
    const sign = v < 0 ? '\u2212' : '';
    return sign + '\u20B9' + Math.abs(v).toLocaleString('en-IN', {
      minimumFractionDigits: decimals,
      maximumFractionDigits: decimals
    });
  },

  _fmtValue(value, money) {
    const v = this._num(value);
    const decimals = Math.abs(v - Math.round(v)) > 0.005 ? 2 : 0;
    return (money ? '\u20B9' : '') + this._fmtNumber(v, decimals);
  },

  _setText(id, text) {
    const el = document.getElementById(id);
    if (el) el.textContent = text;
  },

  _prettyMode(value) {
    return String(value == null ? '' : value).replace(/_/g, ' ');
  },

  _shortLabel(raw) {
    const s = String(raw == null ? '' : raw).trim();
    const m = s.match(/^(\d{4})-(\d{2})-(\d{2})/);
    if (m) {
      const months = ['JAN', 'FEB', 'MAR', 'APR', 'MAY', 'JUN', 'JUL', 'AUG', 'SEP', 'OCT', 'NOV', 'DEC'];
      return Number(m[3]) + ' ' + months[Number(m[2]) - 1];
    }
    return s.length > 7 ? s.slice(0, 7) : s;
  },

  _esc(value) {
    const fn = typeof window !== 'undefined' && typeof window.esc === 'function' ? window.esc : null;
    if (fn) return fn(value);
    return String(value == null ? '' : value).replace(/[&<>"']/g, (c) => ({
      '&': '&amp;',
      '<': '&lt;',
      '>': '&gt;',
      '"': '&quot;',
      "'": '&#39;'
    }[c]));
  },

  _motionOff() {
    return typeof window !== 'undefined' &&
      typeof window.matchMedia === 'function' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  },

  _sanitizeDataset(raw) {
    const labels = Array.isArray(raw && raw.labels) ? raw.labels.map((l) => String(l == null ? '' : l)) : [];
    const a = Array.isArray(raw && raw.series_a) ? raw.series_a.map((v) => this._num(v)) : [];
    const b = Array.isArray(raw && raw.series_b) ? raw.series_b.map((v) => this._num(v)) : [];
    const n = Math.max(labels.length, a.length, b.length);
    const out = { labels: [], a: [], b: [] };
    for (let i = 0; i < n; i++) {
      out.labels.push(labels[i] || 'D' + (i + 1));
      out.a.push(a[i] == null ? 0 : this._num(a[i]));
      out.b.push(b[i] == null ? 0 : this._num(b[i]));
    }
    return out;
  },

  renderCharts() {
    if (!this.data) return;
    const cf = this._sanitizeDataset(this.data.chart_cashflow);
    const rm = this._sanitizeDataset(this.data.chart_rooms);
    const sig = JSON.stringify([cf.labels, cf.a, cf.b, rm.labels, rm.a, rm.b]);
    const changed = this._chartsRendered && sig !== this._chartSig;
    const refresh = this._refreshCharts;
    this._refreshCharts = false;
    this._chartSig = sig;

    const draw = () => {
      const quiet = this._chartsRendered;
      this._drawChart('cashflow', cf, quiet);
      this._drawChart('rooms', rm, quiet);
      this._updateFooters(cf, rm);
      this._chartsRendered = true;
      this._observeResize();
    };

    if (this._chartTimer) {
      clearTimeout(this._chartTimer);
      this._chartTimer = null;
    }

    const stages = [document.getElementById('ax-chart-cashflow'), document.getElementById('ax-chart-rooms')];

    if (!this._motionOff() && this._chartsRendered && (changed || refresh)) {
      stages.forEach((s) => s && s.classList.add('is-morphing'));
      this._chartTimer = setTimeout(() => {
        this._chartTimer = null;
        draw();
        stages.forEach((s) => s && s.classList.remove('is-morphing'));
      }, 150);
    } else {
      stages.forEach((s) => s && s.classList.remove('is-morphing'));
      draw();
    }
  },

  _drawChart(key, ds, quiet) {
    const def = this.CHART_DEFS[key];
    if (!def) return;
    const stage = document.getElementById(def.stageId);
    if (!stage) return;

    // Draw-in runs once on first paint; refreshes fade and resizes redraw silently.
    stage.classList.toggle('ax-quiet', !!quiet);

    const width = Math.max(240, Math.round(stage.clientWidth || 520));
    const height = Math.max(160, Math.round(stage.clientHeight || 238));
    const compact = width < 430;
    const padL = def.money ? (compact ? 44 : 48) : (compact ? 24 : 30);
    const padR = compact ? 10 : 14;
    const padT = 14;
    const padB = compact ? 24 : 26;
    const plotW = Math.max(20, width - padL - padR);
    const plotH = Math.max(20, height - padT - padB);
    const baseY = padT + plotH;

    this._bindStage(stage);
    this._bindGlobalDismiss();

    const labels = ds.labels;
    const a = ds.a;
    const b = ds.b;

    if (!labels.length) {
      let emptyGrid = '';
      for (let i = 0; i <= 3; i++) {
        const y = Math.round(padT + (plotH / 3) * i) + 0.5;
        emptyGrid += '<line class="ax-grid-line" x1="' + padL + '" y1="' + y + '" x2="' + (padL + plotW) + '" y2="' + y + '"></line>';
      }
      stage.innerHTML =
        '<svg class="ax-chart-svg" viewBox="0 0 ' + width + ' ' + height + '" preserveAspectRatio="none" role="img" aria-label="' + this._esc(def.aria) + '">' +
        emptyGrid +
        '<text class="ax-empty-note" x="' + (width / 2) + '" y="' + (padT + plotH / 2) + '" dominant-baseline="middle">NO TELEMETRY IN WINDOW</text>' +
        '</svg>';
      stage._axChart = null;
      stage._axFocus = -1;
      stage.classList.remove('is-inspecting');
      return;
    }

    let peak = 0;
    for (let i = 0; i < labels.length; i++) {
      peak = Math.max(peak, a[i] || 0, b[i] || 0);
    }
    const zero = peak <= 0;
    const scale = zero ? { step: 1, top: 1 } : this._niceScale(peak, compact ? 2 : 3);
    const top = scale.top;
    const step = scale.step;
    const yOf = (v) => padT + plotH - (Math.max(0, Math.min(v, top)) / top) * plotH;
    const xs = labels.map((_, i) =>
      labels.length === 1 ? padL + plotW / 2 : padL + (plotW * i) / (labels.length - 1)
    );
    const ysA = a.map(yOf);
    const ysB = b.map(yOf);

    let grid = '';
    const tickCount = Math.max(1, Math.round(top / step));
    for (let i = 0; i <= tickCount; i++) {
      const val = step * i;
      const y = Math.round(yOf(val)) + 0.5;
      const labelText = zero && i > 0 ? '\u2014' : this._fmtAxis(val, def.money);
      grid += '<line class="ax-grid-line" x1="' + padL + '" y1="' + y + '" x2="' + (padL + plotW) + '" y2="' + y + '"></line>';
      grid += '<text class="ax-axis-label ax-axis-label--y" x="' + (padL - 7) + '" y="' + (y + 3) + '" text-anchor="end">' +
        this._esc(labelText) + '</text>';
    }
    labels.forEach((_, i) => {
      const x = Math.round(xs[i]) + 0.5;
      grid += '<line class="ax-grid-line ax-grid-line--v" x1="' + x + '" y1="' + padT + '" x2="' + x + '" y2="' + baseY + '"></line>';
    });
    grid += '<line class="ax-grid-line" x1="' + padL + '" y1="' + (baseY + 0.5) + '" x2="' + (padL + plotW) + '" y2="' + (baseY + 0.5) + '"></line>';

    const labelStep = compact && labels.length > 8 ? 2 : 1;
    let xLabels = '';
    labels.forEach((label, i) => {
      if (i % labelStep !== 0 && i !== labels.length - 1) return;
      const anchor = labels.length === 1 ? 'middle' : i === 0 ? 'start' : i === labels.length - 1 ? 'end' : 'middle';
      xLabels += '<text class="ax-axis-label" x="' + xs[i].toFixed(2) + '" y="' + (height - 7) + '" text-anchor="' + anchor + '">' +
        this._esc(this._shortLabel(label).toUpperCase()) + '</text>';
    });

    const pathA = this._smoothPath(xs, ysA, padT, baseY);
    const pathB = this._smoothPath(xs, ysB, padT, baseY);
    const areaA = pathA
      ? pathA + ' L ' + xs[xs.length - 1].toFixed(2) + ' ' + baseY.toFixed(2) + ' L ' + xs[0].toFixed(2) + ' ' + baseY.toFixed(2) + ' Z'
      : '';
    const areaB = pathB
      ? pathB + ' L ' + xs[xs.length - 1].toFixed(2) + ' ' + baseY.toFixed(2) + ' L ' + xs[0].toFixed(2) + ' ' + baseY.toFixed(2) + ' Z'
      : '';

    const last = labels.length - 1;
    const markers =
      '<rect class="ax-last-marker" x="' + (xs[last] - 2.5).toFixed(2) + '" y="' + (ysA[last] - 2.5).toFixed(2) + '" width="5" height="5" fill="#0A0D13" stroke="' + def.aColor + '"></rect>' +
      '<rect class="ax-last-marker" x="' + (xs[last] - 2.5).toFixed(2) + '" y="' + (ysB[last] - 2.5).toFixed(2) + '" width="5" height="5" fill="#0A0D13" stroke="' + def.bColor + '"></rect>';

    const zeroNote = zero
      ? '<text class="ax-empty-note" x="' + (width / 2) + '" y="' + (padT + plotH / 2) + '" dominant-baseline="middle">NO RECORDED ACTIVITY / 7D WINDOW</text>'
      : '';

    const gradIdA = 'ax-' + key + '-fa';
    const gradIdB = 'ax-' + key + '-fb';

    stage.innerHTML =
      '<svg class="ax-chart-svg" viewBox="0 0 ' + width + ' ' + height + '" preserveAspectRatio="none" role="img" aria-label="' + this._esc(def.aria) + '">' +
        '<defs>' +
          '<linearGradient id="' + gradIdA + '" x1="0" y1="' + padT + '" x2="0" y2="' + baseY + '" gradientUnits="userSpaceOnUse">' +
            '<stop offset="0" stop-color="' + def.aColor + '" stop-opacity="0.26"></stop>' +
            '<stop offset="0.55" stop-color="' + def.aColor + '" stop-opacity="0.07"></stop>' +
            '<stop offset="1" stop-color="' + def.aColor + '" stop-opacity="0"></stop>' +
          '</linearGradient>' +
          '<linearGradient id="' + gradIdB + '" x1="0" y1="' + padT + '" x2="0" y2="' + baseY + '" gradientUnits="userSpaceOnUse">' +
            '<stop offset="0" stop-color="' + def.bColor + '" stop-opacity="0.20"></stop>' +
            '<stop offset="0.55" stop-color="' + def.bColor + '" stop-opacity="0.05"></stop>' +
            '<stop offset="1" stop-color="' + def.bColor + '" stop-opacity="0"></stop>' +
          '</linearGradient>' +
        '</defs>' +
        grid +
        '<path class="ax-area" d="' + areaA + '" fill="url(#' + gradIdA + ')"></path>' +
        '<path class="ax-area" d="' + areaB + '" fill="url(#' + gradIdB + ')"></path>' +
        '<path class="ax-line ax-line--a" d="' + pathA + '" stroke="' + def.aColor + '" pathLength="1"></path>' +
        '<path class="ax-line ax-line--b" d="' + pathB + '" stroke="' + def.bColor + '" pathLength="1"></path>' +
        markers +
        '<g class="ax-hover" opacity="0">' +
          '<line class="ax-hover-line" x1="0" y1="' + padT + '" x2="0" y2="' + baseY + '"></line>' +
          '<rect class="ax-hover-mark" data-mark="a" x="0" y="0" width="5" height="5" fill="#0A0D13" stroke="' + def.aColor + '"></rect>' +
          '<rect class="ax-hover-mark" data-mark="b" x="0" y="0" width="5" height="5" fill="#0A0D13" stroke="' + def.bColor + '"></rect>' +
        '</g>' +
        xLabels +
        zeroNote +
      '</svg>' +
      '<div class="ax-tip" role="status" aria-hidden="true">' +
        '<div class="ax-tip-day"><span data-tip="day">--</span><span data-tip="idx">--/--</span></div>' +
        '<div class="ax-tip-row"><span class="ax-tip-key" style="--c:' + def.aColor + '"></span><span class="ax-tip-name">' + this._esc(def.aName) + '</span><span class="ax-tip-val" data-tip="a">--</span></div>' +
        '<div class="ax-tip-row"><span class="ax-tip-key" style="--c:' + def.bColor + '"></span><span class="ax-tip-name">' + this._esc(def.bName) + '</span><span class="ax-tip-val" data-tip="b">--</span></div>' +
      '</div>';

    stage._axChart = {
      key: key,
      def: def,
      labels: labels,
      a: a,
      b: b,
      xs: xs,
      ysA: ysA,
      ysB: ysB,
      width: width,
      height: height,
      padT: padT,
      plotH: plotH,
      baseY: baseY
    };
    stage._axFocus = -1;
    stage.classList.remove('is-inspecting');
  },

  _niceScale(max, tickTarget) {
    const safeMax = Math.max(1, this._num(max));
    const rough = safeMax / Math.max(1, tickTarget);
    const mag = Math.pow(10, Math.floor(Math.log10(rough)));
    const norm = rough / mag;
    let mult;
    if (norm <= 1) mult = 1;
    else if (norm <= 2) mult = 2;
    else if (norm <= 2.5) mult = 2.5;
    else if (norm <= 5) mult = 5;
    else mult = 10;
    const step = mult * mag;
    let top = Math.ceil(safeMax / step) * step;
    if (!Number.isFinite(top) || top <= 0) top = step;
    return { step: step, top: top };
  },

  _fmtAxis(value, money) {
    const v = this._num(value);
    const abs = Math.abs(v);
    let text;
    if (abs >= 10000000) text = this._trim(v / 10000000) + 'Cr';
    else if (abs >= 100000) text = this._trim(v / 100000) + 'L';
    else if (abs >= 1000) text = this._trim(v / 1000) + 'k';
    else text = this._trim(v);
    return (money ? '\u20B9' : '') + text;
  },

  _trim(value) {
    if (Math.abs(value) >= 10) return String(Math.round(value));
    const s = value.toFixed(1);
    return s.replace(/\.0$/, '');
  },

  _smoothPath(xs, ys, minY, maxY) {
    const n = Math.min(xs.length, ys.length);
    if (!n) return '';
    if (n === 1) {
      return 'M ' + xs[0].toFixed(2) + ' ' + ys[0].toFixed(2) + ' L ' + (xs[0] + 0.01).toFixed(2) + ' ' + ys[0].toFixed(2);
    }
    let d = 'M ' + xs[0].toFixed(2) + ' ' + ys[0].toFixed(2);
    for (let i = 0; i < n - 1; i++) {
      const p0x = i > 0 ? xs[i - 1] : xs[i];
      const p0y = i > 0 ? ys[i - 1] : ys[i];
      const p1x = xs[i];
      const p1y = ys[i];
      const p2x = xs[i + 1];
      const p2y = ys[i + 1];
      const p3x = i + 2 < n ? xs[i + 2] : p2x;
      const p3y = i + 2 < n ? ys[i + 2] : p2y;
      const t = 1 / 6;
      const cp1x = p1x + (p2x - p0x) * t;
      const cp1y = Math.max(minY, Math.min(maxY, p1y + (p2y - p0y) * t));
      const cp2x = p2x - (p3x - p1x) * t;
      const cp2y = Math.max(minY, Math.min(maxY, p2y - (p3y - p1y) * t));
      d += ' C ' + cp1x.toFixed(2) + ' ' + cp1y.toFixed(2) + ', ' +
        cp2x.toFixed(2) + ' ' + cp2y.toFixed(2) + ', ' +
        p2x.toFixed(2) + ' ' + p2y.toFixed(2);
    }
    return d;
  },

  _updateFooters(cf, rm) {
    const sum = (arr) => arr.reduce((acc, v) => acc + this._num(v), 0);
    const inSum = sum(cf.a);
    const outSum = sum(cf.b);
    const net = inSum - outSum;

    const setFoot = (id, text, negative) => {
      const el = document.getElementById(id);
      if (!el) return;
      el.textContent = text;
      el.classList.toggle('is-negative', !!negative);
    };

    setFoot('ax-cf-sum-in', this._fmtMoney(inSum), false);
    setFoot('ax-cf-sum-out', this._fmtMoney(outSum), false);
    setFoot('ax-cf-net', this._fmtMoney(net), net < 0);

    const created = sum(rm.a);
    const completed = sum(rm.b);
    const rate = created > 0 ? (completed / created) * 100 : 0;
    setFoot('ax-rm-sum-created', this._fmtNumber(created, 0), false);
    setFoot('ax-rm-sum-completed', this._fmtNumber(completed, 0), false);
    setFoot('ax-rm-sum-rate', rate > 0 ? rate.toFixed(rate >= 10 ? 0 : 1) + '%' : '0%', false);
  },

  _bindStage(stage) {
    if (stage.dataset.axBound === '1') return;
    stage.dataset.axBound = '1';
    stage.addEventListener('pointermove', (e) => this._onPointerMove(e, stage));
    stage.addEventListener('pointerdown', (e) => this._onPointerMove(e, stage));
    stage.addEventListener('pointerleave', (e) => {
      if (e.pointerType === 'mouse' || e.pointerType === 'pen') this._hideTip(stage);
    });
    stage.addEventListener('focus', () => {
      const g = stage._axChart;
      if (g && g.xs.length && !(stage._axFocus >= 0)) {
        this._showIndex(stage, g.xs.length - 1, g.padT + g.plotH * 0.3);
      }
    });
    stage.addEventListener('blur', () => this._hideTip(stage));
    stage.addEventListener('keydown', (e) => this._onKey(e, stage));
  },

  _bindGlobalDismiss() {
    if (this._docDismissBound) return;
    this._docDismissBound = true;
    document.addEventListener('pointerdown', (e) => {
      const target = e.target instanceof Element ? e.target : null;
      const owner = target ? target.closest('.ax-chart-stage') : null;
      // Tapping outside a stage — or on the other chart — dismisses its tooltip.
      const stages = [document.getElementById('ax-chart-cashflow'), document.getElementById('ax-chart-rooms')];
      for (let i = 0; i < stages.length; i++) {
        if (stages[i] && stages[i] !== owner) this._hideTip(stages[i]);
      }
    }, true);
  },

  _onPointerMove(e, stage) {
    const g = stage._axChart;
    if (!g || !g.xs.length) return;
    const rect = stage.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    const x = ((e.clientX - rect.left) / rect.width) * g.width;
    let idx = 0;
    let best = Infinity;
    for (let i = 0; i < g.xs.length; i++) {
      const dist = Math.abs(g.xs[i] - x);
      if (dist < best) {
        best = dist;
        idx = i;
      }
    }
    const py = ((e.clientY - rect.top) / rect.height) * g.height;
    this._showIndex(stage, idx, py);
  },

  _showIndex(stage, idx, pointerY) {
    const g = stage._axChart;
    if (!g || idx < 0 || idx >= g.xs.length) return;
    const hover = stage.querySelector('.ax-hover');
    const tip = stage.querySelector('.ax-tip');
    if (!hover || !tip) return;

    const x = g.xs[idx];
    hover.setAttribute('opacity', '1');
    const line = hover.querySelector('.ax-hover-line');
    if (line) {
      line.setAttribute('x1', x);
      line.setAttribute('x2', x);
    }
    const markA = hover.querySelector('[data-mark="a"]');
    if (markA) {
      markA.setAttribute('x', x - 2.5);
      markA.setAttribute('y', g.ysA[idx] - 2.5);
    }
    const markB = hover.querySelector('[data-mark="b"]');
    if (markB) {
      markB.setAttribute('x', x - 2.5);
      markB.setAttribute('y', g.ysB[idx] - 2.5);
    }

    const day = tip.querySelector('[data-tip="day"]');
    if (day) day.textContent = this._shortLabel(g.labels[idx]).toUpperCase();
    const counter = tip.querySelector('[data-tip="idx"]');
    if (counter) counter.textContent = String(idx + 1).padStart(2, '0') + '/' + String(g.xs.length).padStart(2, '0');
    const valA = tip.querySelector('[data-tip="a"]');
    if (valA) valA.textContent = this._fmtValue(g.a[idx], g.def.money);
    const valB = tip.querySelector('[data-tip="b"]');
    if (valB) valB.textContent = this._fmtValue(g.b[idx], g.def.money);

    tip.classList.add('is-on');
    tip.setAttribute('aria-hidden', 'false');
    stage.classList.add('is-inspecting');
    stage._axFocus = idx;

    const tw = tip.offsetWidth || 170;
    const th = tip.offsetHeight || 70;
    let left = x + 14;
    if (left + tw > g.width - 8) left = x - tw - 14;
    left = Math.max(8, Math.min(left, g.width - tw - 8));

    const py = typeof pointerY === 'number' && Number.isFinite(pointerY)
      ? pointerY
      : g.padT + g.plotH * 0.3;
    let top = py - th - 14;
    if (top < 8) top = py + 18;
    top = Math.max(8, Math.min(top, g.height - th - 8));

    tip.style.transform = 'translate3d(' + Math.round(left) + 'px, ' + Math.round(top) + 'px, 0)';
  },

  _hideTip(stage) {
    if (!stage) return;
    const tip = stage.querySelector('.ax-tip');
    if (tip) {
      tip.classList.remove('is-on');
      tip.setAttribute('aria-hidden', 'true');
    }
    const hover = stage.querySelector('.ax-hover');
    if (hover) hover.setAttribute('opacity', '0');
    stage.classList.remove('is-inspecting');
    stage._axFocus = -1;
  },

  _onKey(e, stage) {
    const g = stage._axChart;
    if (!g || !g.xs.length) return;
    if (e.key === 'Escape') {
      this._hideTip(stage);
      stage.blur();
      return;
    }
    if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
    e.preventDefault();
    const current = typeof stage._axFocus === 'number' && stage._axFocus >= 0
      ? stage._axFocus
      : g.xs.length - 1;
    const next = Math.max(0, Math.min(g.xs.length - 1, current + (e.key === 'ArrowRight' ? 1 : -1)));
    this._showIndex(stage, next, g.padT + g.plotH * 0.35);
  },

  _observeResize() {
    const grid = document.getElementById('ax-charts-grid');
    if (!grid) return;
    if (this._resizeObserver || typeof ResizeObserver !== 'function') return;
    this._lastGridW = grid.clientWidth;
    this._resizeObserver = new ResizeObserver(() => {
      const w = grid.clientWidth;
      if (!w || Math.abs(w - this._lastGridW) < 2) return;
      this._lastGridW = w;
      clearTimeout(this._resizeTimer);
      this._resizeTimer = setTimeout(() => {
        if (typeof ArenaCore !== 'undefined' && ArenaCore.activeTab === 'analytics') {
          this.renderCharts();
        }
      }, 120);
    });
    this._resizeObserver.observe(grid);
  }
};

window.TabAnalytics = TabAnalytics;
