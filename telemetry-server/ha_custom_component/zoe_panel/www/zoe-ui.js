const STYLES = `
  :host {
    --z-bg: var(--primary-background-color, #f4f6f9);
    --z-surface: var(--card-background-color, #ffffff);
    --z-surface-2: var(--secondary-background-color, #f1f5f9);
    --z-surface-hover: rgba(15, 23, 42, 0.04);
    --z-border: var(--divider-color, rgba(15, 23, 42, 0.10));
    --z-text: var(--primary-text-color, #0f172a);
    --z-text-muted: var(--secondary-text-color, #64748b);
    --z-accent: var(--primary-color, #0284c7);
    --z-accent-soft: rgba(2, 132, 199, 0.10);
    --z-ok: #16a34a;
    --z-ok-soft: rgba(22, 163, 74, 0.12);
    --z-warn: #d97706;
    --z-warn-soft: rgba(217, 119, 6, 0.14);
    --z-crit: #dc2626;
    --z-crit-soft: rgba(220, 38, 38, 0.12);
    --z-shadow: var(--ha-card-box-shadow, 0 1px 3px rgba(15, 23, 42, 0.06), 0 1px 2px rgba(15, 23, 42, 0.04));
    --z-radius: var(--ha-card-border-radius, 12px);
    --z-modal-bg: rgba(15, 23, 42, 0.48);

    display: block;
    background: var(--z-bg);
    color: var(--z-text);
    font-family: var(--paper-font-body1_-_font-family, system-ui, -apple-system, "Segoe UI", Roboto, sans-serif);
    font-variant-numeric: tabular-nums;
    min-height: 100%;
    box-sizing: border-box;
    line-height: 1.45;
  }
  :host(:not([embedded-ha])) {
    min-height: 100vh;
    min-height: 100dvh;
  }
  :host([data-theme="dark"]) {
    --z-bg: var(--primary-background-color, #111418);
    --z-surface: var(--card-background-color, #1c2128);
    --z-surface-2: var(--secondary-background-color, #242b35);
    --z-surface-hover: rgba(255, 255, 255, 0.05);
    --z-border: var(--divider-color, rgba(255, 255, 255, 0.10));
    --z-text: var(--primary-text-color, #f1f5f9);
    --z-text-muted: var(--secondary-text-color, #94a3b8);
    --z-accent: var(--primary-color, #38bdf8);
    --z-accent-soft: rgba(56, 189, 248, 0.14);
    --z-ok: #22c55e;
    --z-ok-soft: rgba(34, 197, 94, 0.16);
    --z-warn: #f59e0b;
    --z-warn-soft: rgba(245, 158, 11, 0.18);
    --z-crit: #ef4444;
    --z-crit-soft: rgba(239, 68, 68, 0.18);
    --z-shadow: var(--ha-card-box-shadow, 0 2px 6px rgba(0, 0, 0, 0.28));
    --z-modal-bg: rgba(0, 0, 0, 0.65);
  }
  *, *::before, *::after { box-sizing: border-box; }

  .wrap {
    max-width: 1360px;
    margin: 0 auto;
    padding: 20px 24px 32px;
  }
  @media (max-width: 640px) {
    .wrap { padding: 14px 12px 24px; }
  }

  /* Header / top meta strip */
  header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 12px;
    flex-wrap: wrap;
    margin-bottom: 16px;
  }
  header.standalone {
    border-bottom: 1px solid var(--z-border);
    padding-bottom: 14px;
  }
  .head-left { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
  h1 {
    font-size: 20px;
    line-height: 1.25;
    margin: 0;
    font-weight: 600;
    color: var(--z-text);
    letter-spacing: -0.01em;
  }
  .meta-line {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    color: var(--z-text-muted);
    font-size: 12.5px;
  }
  .mono {
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    font-size: 12px;
  }
  .dot-sep { opacity: 0.45; }
  .head-right {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
  }

  /* Status pills */
  .pill {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 4px 10px;
    border-radius: 999px;
    font-size: 12px;
    font-weight: 500;
    border: 1px solid transparent;
    white-space: nowrap;
  }
  .pill-dot {
    width: 7px;
    height: 7px;
    border-radius: 50%;
    background: currentColor;
  }
  .pill-ok { background: var(--z-ok-soft); color: var(--z-ok); border-color: rgba(22, 163, 74, 0.22); }
  .pill-accent { background: var(--z-accent-soft); color: var(--z-accent); border-color: rgba(2, 132, 199, 0.22); }
  .pill-warn { background: var(--z-warn-soft); color: var(--z-warn); border-color: rgba(217, 119, 6, 0.24); }
  .pill-crit { background: var(--z-crit-soft); color: var(--z-crit); border-color: rgba(220, 38, 38, 0.24); }
  .pill-muted { background: var(--z-surface-2); color: var(--z-text-muted); border-color: var(--z-border); }

  /* Segmented pill tabs */
  .tabs-wrap {
    margin-bottom: 18px;
    overflow-x: auto;
    padding-bottom: 2px;
  }
  .tabs {
    display: inline-flex;
    gap: 4px;
    padding: 4px;
    background: var(--z-surface-2);
    border: 1px solid var(--z-border);
    border-radius: 10px;
    min-width: max-content;
  }
  .tab {
    display: inline-flex;
    align-items: center;
    gap: 7px;
    background: transparent;
    color: var(--z-text-muted);
    border: 1px solid transparent;
    border-radius: 7px;
    padding: 7px 14px;
    font-size: 13px;
    font-weight: 500;
    cursor: pointer;
    font-family: inherit;
    transition: background 0.15s ease, color 0.15s ease, box-shadow 0.15s ease;
  }
  .tab:hover {
    color: var(--z-text);
    background: var(--z-surface-hover);
  }
  .tab.active {
    background: var(--z-surface);
    color: var(--z-accent);
    border-color: var(--z-border);
    box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08);
  }
  .tab svg { width: 15px; height: 15px; flex-shrink: 0; }

  /* Language switcher & range buttons */
  .lang-switch {
    display: inline-flex;
    align-items: center;
    padding: 2px;
    background: var(--z-surface-2);
    border: 1px solid var(--z-border);
    border-radius: 8px;
    gap: 2px;
  }
  .lang-btn {
    border: none;
    background: transparent;
    color: var(--z-text-muted);
    font-family: inherit;
    font-size: 11.5px;
    font-weight: 600;
    padding: 4px 8px;
    border-radius: 6px;
    cursor: pointer;
    letter-spacing: 0.03em;
    transition: background 0.15s ease, color 0.15s ease;
  }
  .lang-btn:hover { color: var(--z-text); }
  .lang-btn.active {
    background: var(--z-surface);
    color: var(--z-accent);
    box-shadow: 0 1px 2px rgba(0, 0, 0, 0.08);
  }
  .range-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    flex-wrap: wrap;
    margin-bottom: 16px;
  }
  .range-label {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--z-text-muted);
    text-transform: uppercase;
    letter-spacing: 0.04em;
  }
  .range-pills {
    display: inline-flex;
    flex-wrap: wrap;
    gap: 4px;
    padding: 4px;
    background: var(--z-surface-2);
    border: 1px solid var(--z-border);
    border-radius: 10px;
  }
  .range-btn {
    border: 1px solid transparent;
    background: transparent;
    color: var(--z-text-muted);
    font-family: inherit;
    font-size: 12.5px;
    font-weight: 500;
    padding: 5px 11px;
    border-radius: 7px;
    cursor: pointer;
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .range-btn:hover {
    color: var(--z-text);
    background: var(--z-surface-hover);
  }
  .range-btn.active {
    background: var(--z-surface);
    color: var(--z-accent);
    border-color: var(--z-border);
    box-shadow: 0 1px 2px rgba(0, 0, 0, 0.08);
  }

  /* Cards */
  .card {
    background: var(--z-surface);
    border: 1px solid var(--z-border);
    border-radius: var(--z-radius);
    padding: 18px 20px;
    margin-bottom: 16px;
    box-shadow: var(--z-shadow);
  }
  .card-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 10px;
    margin-bottom: 12px;
    flex-wrap: wrap;
  }
  h2 {
    font-size: 13px;
    text-transform: uppercase;
    letter-spacing: 0.04em;
    color: var(--z-text-muted);
    margin: 0;
    font-weight: 600;
    display: inline-flex;
    align-items: center;
    gap: 7px;
  }
  h2 svg { width: 15px; height: 15px; opacity: 0.85; }

  /* Hero Vehicle Status Card */
  .hero-card {
    display: grid;
    grid-template-columns: 1.25fr 1fr;
    gap: 24px;
    align-items: center;
    padding: 20px 22px;
  }
  @media (max-width: 860px) {
    .hero-card { grid-template-columns: 1fr; gap: 18px; }
  }
  .hero-soc-block {
    display: flex;
    flex-direction: column;
    gap: 10px;
  }
  .hero-soc-top {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
  }
  .hero-label {
    font-size: 12px;
    text-transform: uppercase;
    letter-spacing: 0.05em;
    color: var(--z-text-muted);
    font-weight: 600;
  }
  .hero-soc-value {
    font-size: 40px;
    line-height: 1;
    font-weight: 700;
    letter-spacing: -0.02em;
  }
  .hero-soc-unit {
    font-size: 18px;
    font-weight: 500;
    color: var(--z-text-muted);
    margin-left: 3px;
  }
  .progress-track {
    width: 100%;
    height: 10px;
    background: var(--z-surface-2);
    border-radius: 999px;
    overflow: hidden;
    border: 1px solid var(--z-border);
  }
  .progress-fill {
    height: 100%;
    border-radius: 999px;
    transition: width 0.35s ease;
  }
  .progress-fill.sm { height: 6px; }
  .fill-ok { background: var(--z-ok); }
  .fill-warn { background: var(--z-warn); }
  .fill-crit { background: var(--z-crit); }
  .fill-accent { background: var(--z-accent); }
  .hero-chips {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 2px;
  }
  .chip {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    font-size: 12.5px;
    color: var(--z-text-muted);
    background: var(--z-surface-2);
    border: 1px solid var(--z-border);
    padding: 4px 10px;
    border-radius: 8px;
  }
  .chip strong { color: var(--z-text); font-weight: 600; }

  .hero-vitals {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 12px;
    padding-left: 22px;
    border-left: 1px solid var(--z-border);
  }
  @media (max-width: 860px) {
    .hero-vitals {
      padding-left: 0;
      padding-top: 16px;
      border-left: none;
      border-top: 1px solid var(--z-border);
    }
  }
  .vital {
    display: flex;
    flex-direction: column;
    gap: 4px;
    min-width: 0;
  }
  .vital-label {
    font-size: 11.5px;
    color: var(--z-text-muted);
    font-weight: 500;
  }
  .vital-value {
    font-size: 20px;
    font-weight: 600;
    line-height: 1.2;
    display: flex;
    align-items: baseline;
    gap: 4px;
    flex-wrap: wrap;
  }
  .vital-unit {
    font-size: 12px;
    font-weight: 500;
    color: var(--z-text-muted);
  }

  /* 4-Column KPI Grid */
  .kpi-grid {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 14px;
    margin-bottom: 16px;
  }
  @media (max-width: 900px) {
    .kpi-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  }
  @media (max-width: 520px) {
    .kpi-grid { grid-template-columns: 1fr; }
  }
  .kpi-card {
    background: var(--z-surface);
    border: 1px solid var(--z-border);
    border-radius: var(--z-radius);
    padding: 16px 18px;
    box-shadow: var(--z-shadow);
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .kpi-top {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 8px;
  }
  .kpi-label {
    font-size: 12px;
    font-weight: 600;
    color: var(--z-text-muted);
  }
  .kpi-icon {
    width: 32px;
    height: 32px;
    border-radius: 9px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
  }
  .kpi-icon svg { width: 17px; height: 17px; }
  .icon-accent { background: var(--z-accent-soft); color: var(--z-accent); }
  .icon-ok { background: var(--z-ok-soft); color: var(--z-ok); }
  .icon-warn { background: var(--z-warn-soft); color: var(--z-warn); }
  .icon-muted { background: var(--z-surface-2); color: var(--z-text-muted); }

  .kpi-val {
    font-size: 26px;
    font-weight: 700;
    line-height: 1.15;
    letter-spacing: -0.015em;
  }
  .kpi-unit {
    font-size: 13px;
    font-weight: 500;
    color: var(--z-text-muted);
    margin-left: 3px;
  }
  .kpi-sub {
    font-size: 12px;
    color: var(--z-text-muted);
  }

  .ok { color: var(--z-ok); }
  .blue { color: var(--z-accent); }
  .warn { color: var(--z-warn); }
  .crit { color: var(--z-crit); }

  .two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
  @media (max-width: 900px) { .two-col { grid-template-columns: 1fr; } }
  .two-col > .card { margin-bottom: 16px; }

  /* Chart wrappers */
  .chart-wrap {
    width: 100%;
    overflow: hidden;
  }
  .chart-wrap svg {
    display: block;
    width: 100%;
    height: auto;
  }
  .chart-caption {
    margin-top: 6px;
    font-size: 11.5px;
    color: var(--z-text-muted);
  }

  /* Toolbar / forms / buttons */
  .toolbar {
    display: flex;
    gap: 8px;
    flex-wrap: wrap;
    align-items: center;
    margin-bottom: 14px;
  }
  input, select {
    background: var(--z-surface);
    color: var(--z-text);
    border: 1px solid var(--z-border);
    border-radius: 8px;
    padding: 7px 11px;
    font-size: 13px;
    font-family: inherit;
    transition: border-color 0.15s ease, box-shadow 0.15s ease;
  }
  input:focus, select:focus {
    outline: none;
    border-color: var(--z-accent);
    box-shadow: 0 0 0 2px var(--z-accent-soft);
  }
  button.btn {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 6px;
    background: var(--z-surface);
    color: var(--z-text);
    border: 1px solid var(--z-border);
    border-radius: 8px;
    padding: 7px 12px;
    font-size: 12.5px;
    font-weight: 500;
    font-family: inherit;
    cursor: pointer;
    transition: background 0.15s ease, border-color 0.15s ease, color 0.15s ease;
  }
  button.btn:hover:not(:disabled) { background: var(--z-surface-2); }
  button.btn:disabled { opacity: 0.45; cursor: not-allowed; }
  button.btn-primary {
    background: var(--z-accent);
    border-color: var(--z-accent);
    color: #ffffff;
  }
  button.btn-primary:hover:not(:disabled) { filter: brightness(0.92); background: var(--z-accent); }
  button.btn-danger {
    background: var(--z-crit-soft);
    border-color: rgba(220, 38, 38, 0.35);
    color: var(--z-crit);
  }
  button.btn-danger:hover:not(:disabled) { filter: brightness(0.96); background: var(--z-crit-soft); }
  button.btn-sm { padding: 5px 10px; font-size: 12px; }
  button.btn-icon {
    padding: 6px;
    width: 32px;
    height: 32px;
    border-radius: 8px;
  }
  button.btn svg { width: 14px; height: 14px; flex-shrink: 0; }

  .summary-bar {
    display: flex;
    gap: 18px;
    flex-wrap: wrap;
    font-size: 13px;
    padding: 10px 14px;
    background: var(--z-surface-2);
    border: 1px solid var(--z-border);
    border-radius: 9px;
    margin-bottom: 14px;
  }
  .summary-bar strong { color: var(--z-text); font-weight: 600; }
  .summary-bar span { color: var(--z-text-muted); }

  /* Tables */
  .table-wrap { overflow-x: auto; }
  table { width: 100%; border-collapse: collapse; font-size: 13px; }
  th, td {
    text-align: left;
    padding: 10px 8px;
    border-bottom: 1px solid var(--z-border);
    vertical-align: top;
  }
  th {
    color: var(--z-text-muted);
    font-weight: 600;
    font-size: 11px;
    text-transform: uppercase;
    letter-spacing: 0.04em;
    white-space: nowrap;
  }
  tbody tr:last-child td { border-bottom: none; }
  tbody tr:hover { background: var(--z-surface-hover); }
  tr.clickable { cursor: pointer; }
  tr.trip-inferred { background: rgba(217, 119, 6, 0.08); }
  tr.trip-inferred td:first-child { border-left: 3px dashed var(--z-warn); }
  .badge-inferred {
    background: var(--z-warn-soft);
    color: var(--z-warn);
    border-color: rgba(217, 119, 6, 0.3);
  }
  a.map-link {
    color: var(--z-accent);
    text-decoration: none;
    font-size: 11.5px;
    margin-left: 5px;
    font-weight: 500;
  }
  a.map-link:hover { text-decoration: underline; }
  .note {
    color: var(--z-text-muted);
    font-size: 11.5px;
    margin-top: 2px;
    font-style: italic;
  }
  .pager {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-top: 14px;
    padding-top: 10px;
    border-top: 1px solid var(--z-border);
    font-size: 12.5px;
    color: var(--z-text-muted);
    flex-wrap: wrap;
    gap: 8px;
  }

  /* 96-cell heatmap */
  .cells { display: grid; grid-template-columns: repeat(12, 1fr); gap: 5px; }
  @media (max-width: 820px) { .cells { grid-template-columns: repeat(8, 1fr); } }
  @media (max-width: 520px) { .cells { grid-template-columns: repeat(6, 1fr); } }
  .cell {
    padding: 5px 3px;
    border-radius: 6px;
    text-align: center;
    font-size: 10.5px;
    border: 1px solid var(--z-border);
    background: var(--z-surface-2);
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  }
  .cell-idx { color: var(--z-text-muted); font-size: 9px; margin-bottom: 1px; }
  .cell-ok { background: var(--z-ok-soft); border-color: rgba(22, 163, 74, 0.35); color: var(--z-text); }
  .cell-warn { background: var(--z-warn-soft); border-color: rgba(217, 119, 6, 0.45); color: var(--z-text); }
  .cell-crit { background: var(--z-crit-soft); border-color: rgba(220, 38, 38, 0.55); color: var(--z-text); }

  /* Empty states & banners */
  .empty {
    display: flex;
    align-items: center;
    gap: 10px;
    color: var(--z-text-muted);
    font-size: 13px;
    padding: 14px 12px;
    background: var(--z-surface-2);
    border-radius: 9px;
  }
  .empty svg { width: 18px; height: 18px; flex-shrink: 0; opacity: 0.7; }
  .status-banner {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 12px 14px;
    border-radius: 9px;
    font-size: 13px;
    font-weight: 500;
  }
  .status-banner svg { width: 18px; height: 18px; flex-shrink: 0; }
  .status-banner-ok {
    background: var(--z-ok-soft);
    color: var(--z-ok);
    border: 1px solid rgba(22, 163, 74, 0.24);
  }
  .error {
    color: var(--z-crit);
    background: var(--z-crit-soft);
    border: 1px solid rgba(220, 38, 38, 0.28);
    border-radius: 9px;
    font-size: 13px;
    padding: 10px 14px;
    margin-bottom: 14px;
  }

  /* Modal */
  .modal-bg {
    position: fixed;
    inset: 0;
    background: var(--z-modal-bg);
    backdrop-filter: blur(2px);
    display: flex;
    align-items: center;
    justify-content: center;
    z-index: 9999;
    padding: 16px;
  }
  .modal {
    background: var(--z-surface);
    color: var(--z-text);
    border: 1px solid var(--z-border);
    border-radius: 14px;
    padding: 20px 22px;
    width: 100%;
    max-width: 440px;
    max-height: 90vh;
    overflow-y: auto;
    box-shadow: 0 20px 40px rgba(0, 0, 0, 0.22);
  }
  .modal-lg { max-width: 520px; }
  .modal label { display: block; font-size: 12px; font-weight: 500; color: var(--z-text-muted); margin: 12px 0 4px; }
  .modal input, .modal select { width: 100%; }
  .modal textarea {
    width: 100%;
    resize: vertical;
    min-height: 68px;
    font: inherit;
    background: var(--z-surface-2);
    color: var(--z-text);
    border: 1px solid var(--z-border);
    border-radius: 8px;
    padding: 8px 10px;
  }
  .modal-err {
    color: var(--z-crit);
    background: var(--z-crit-soft);
    border: 1px solid rgba(220, 38, 38, 0.28);
    border-radius: 8px;
    font-size: 12.5px;
    padding: 8px 10px;
    margin-top: 10px;
    display: none;
  }
  .modal-actions { display: flex; gap: 8px; justify-content: flex-end; margin-top: 18px; }

  .badge {
    display: inline-flex;
    align-items: center;
    padding: 2px 8px;
    border-radius: 999px;
    font-size: 11px;
    font-weight: 500;
    background: var(--z-surface-2);
    color: var(--z-text);
    border: 1px solid var(--z-border);
  }
  .form-row {
    display: grid;
    grid-template-columns: 2fr 1fr 1fr 1fr 1fr auto;
    gap: 8px;
    align-items: end;
  }
  @media (max-width: 820px) { .form-row { grid-template-columns: 1fr 1fr; } }
  .form-row input, .form-row select { width: 100%; }
`;

const ICONS = {
  overview: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/></svg>`,
  trips: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="6" cy="19" r="3"/><path d="M9 19h8.5a3.5 3.5 0 0 0 0-7h-11a3.5 3.5 0 0 1 0-7H15"/><circle cx="18" cy="5" r="3"/></svg>`,
  charges: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/></svg>`,
  months: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="18" rx="2"/><line x1="16" y1="2" x2="16" y2="6"/><line x1="8" y1="2" x2="8" y2="6"/><line x1="3" y1="10" x2="21" y2="10"/></svg>`,
  battery: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="1" y="6" width="18" height="12" rx="2"/><line x1="23" y1="10" x2="23" y2="14"/></svg>`,
  gauge: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 14l4-4"/><path d="M3.34 19a10 10 0 1 1 17.32 0"/></svg>`,
  heart: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 12h-4l-3 9L9 3l-3 9H2"/></svg>`,
  pin: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0 1 18 0z"/><circle cx="12" cy="10" r="3"/></svg>`,
  edit: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/></svg>`,
  refresh: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="23 4 23 10 17 10"/><path d="M20.49 15a9 9 0 1 1-2.12-9.36L23 10"/></svg>`,
  check: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>`,
  alert: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>`,
  sun: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="5"/><line x1="12" y1="1" x2="12" y2="3"/><line x1="12" y1="21" x2="12" y2="23"/><line x1="4.22" y1="4.22" x2="5.64" y2="5.64"/><line x1="18.36" y1="18.36" x2="19.78" y2="19.78"/><line x1="1" y1="12" x2="3" y2="12"/><line x1="21" y1="12" x2="23" y2="12"/><line x1="4.22" y1="19.78" x2="5.64" y2="18.36"/><line x1="18.36" y1="5.64" x2="19.78" y2="4.22"/></svg>`,
  moon: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/></svg>`,
  info: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/></svg>`,
  download: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>`,
  wallet: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12V7H5a2 2 0 0 1 0-4h14v4"/><path d="M3 5v14a2 2 0 0 0 2 2h16v-5"/><path d="M18 12a2 2 0 0 0 0 4h4v-4Z"/></svg>`,
  trash: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><path d="M10 11v6"/><path d="M14 11v6"/><path d="M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2"/></svg>`,
  plus: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/></svg>`,
};

const CHART_RANGES = [
  { id: "7d", days: 7 },
  { id: "14d", days: 14 },
  { id: "30d", days: 30 },
  { id: "180d", days: 180 },
  { id: "365d", days: 365 },
  { id: "1825d", days: 1825 },
  { id: "all", days: null },
];

const I18N = {
  en: {
    place_home: "Home",
    place_charger: "Charger",
    place_work: "Work",
    place_general: "Other",
    tab_overview: "Overview",
    tab_trips: "Trips",
    tab_charges: "Charging",
    tab_costs: "Costs",
    tab_charts: "Charts",
    tab_battery: "Battery",
    tab_settings: "Settings",
    tab_dtc: "Diagnostics",
    dtc_active: "Active",
    dtc_recurring: "Recurring",
    dtc_cleared: "Cleared",
    dtc_total_events: "Total events",
    dtc_all_ecus: "All ECUs",
    dtc_all_events: "All events",
    dtc_search_ph: "Search code, ECU, title, note…",
    dtc_empty: "No DTC events recorded yet.",
    dtc_col_time: "Date & time",
    dtc_col_ecu: "ECU / Code",
    dtc_col_event: "Event",
    dtc_col_title: "Description",
    dtc_col_odo: "Odometer / ECU",
    dtc_col_note: "Note",
    dtc_edit_note: "Edit DTC note",
    dtc_confirm_delete: "Delete this DTC event from server history?",
    dtc_ev_DETECTED: "Detected",
    dtc_ev_CLEARED: "Cleared",
    dtc_ev_PERSISTED_AFTER_CLEAR: "Persisted",
    dtc_ev_REAPPEARED: "Reappeared",
    dtc_ev_RESOLVED_BY_CAR: "Resolved",
    id_col: "ID",
    copy_id_hint: "Click to copy full ID",
    copied_id: "ID copied",
    merged_segments_fmt: "merged segments",
    inferred_badge: "Estimated",
    inferred_tooltip: "Inferred missing trip from odometer, battery state, and location (not uploaded from car)",
    inferred_window_fmt: "Estimated between",
    inferred_of_which: "estimated",
    inferred_modal_hint: "This trip was inferred from odometer, battery state, and location. Saving overrides its places/note; deleting hides it.",
    discontinuity_badge: "Location jump",
    confirm_delete_trip: "Delete this trip permanently?",
    confirm_delete_charge: "Delete this charging session permanently?",
    confirm_delete_expense: "Delete this expense permanently?",
    costs_total_title: "Total operating cost",
    costs_charging_title: "Charging cost",
    costs_service_title: "Service & maintenance",
    costs_per_km_title: "Cost per km",
    costs_averages_title: "Lifetime & overall averages",
    costs_km_charging: "Charging / km",
    costs_km_service: "Service / km",
    costs_km_total: "Total / km",
    costs_100km_charging: "Charging / 100 km",
    costs_100km_total: "Total / 100 km",
    costs_avg_kwh_price: "Avg. price / kWh",
    costs_avg_month_chg: "Avg. month (charging)",
    costs_avg_month_total: "Avg. month (total)",
    costs_avg_per_charge: "Avg. per charge",
    costs_effective_dist: "Effective distance",
    costs_monthly_chart: "Monthly total costs (CZK)",
    costs_by_category: "Breakdown by category",
    costs_expenses_title: "Service & maintenance records",
    costs_no_expenses: "No service or maintenance expenses logged yet.",
    costs_title_ph: "e.g. Tire change, wipers…",
    costs_amount_ph: "Amount",
    costs_odo_ph: "Odometer km",
    costs_note_ph: "Optional note…",
    costs_edit_expense: "Edit expense",
    costs_modal_add_title: "Add service / maintenance record",
    costs_what: "What (service / item)",
    costs_where: "Where (shop / service)",
    costs_where_ph: "e.g. Tire shop, Renault service, Auto Kelly…",
    costs_how_much: "How much",
    costs_where_col: "Where",
    costs_converted_preview: "Converted total:",
    costs_cat_charging: "Charging",
    costs_cat_service: "Service",
    costs_cat_tires: "Tires",
    costs_cat_insurance: "Insurance",
    costs_cat_inspection: "Inspection (STK)",
    costs_cat_accessories: "Accessories",
    costs_cat_other: "Other",
    costs_records_word: "records",
    costs_month_count_fmt: "months",
    costs_fill_required: "Please enter a title, date, and valid amount.",
    costs_save_failed: "Failed to save expense:",
    costs_delete_failed: "Failed to delete:",
    departure: "Departure",
    arrival: "Arrival",
    pauses: "Pauses",
    odo_end: "Odometer",
    note_col: "Note",
    outside_temp: "Temp",
    distance_col: "Distance",
    speed_col: "Speed",
    battery_temp_col: "Battery",
    energy_col: "Energy",
    provider: "Provider",
    provider_ph: "e.g. CEZ, PRE, Ionity",
    price_per_kwh: "Price / kWh",
    currency: "Currency",
    extra_fee: "Extra fee",
    extra_fee_ph: "e.g. parking / idle fee",
    exchange_rate: "Exchange rate",
    target_currency: "Target currency",
    total_cost: "Total cost",
    converted_total: "Converted total",
    fx_section: "Currency conversion",
    edit_place: "Edit place",
    last_data: "Last data:",
    refresh: "Refresh",
    loading: "Loading data…",
    light_mode: "Light mode",
    dark_mode: "Dark mode",
    toggle_theme: "Toggle theme",
    toggle_lang: "Language",
    status_charging: "Charging",
    status_waiting: "Waiting for first data",
    status_idle: "Idle",
    soc_label: "Battery state of charge (SoC)",
    charging_chip: "Charging",
    real_soc: "Real SoC",
    avail_energy: "Available energy",
    battery_temp: "Battery temp",
    hv_voltage: "HV voltage",
    charge_power: "Charge power",
    soh_label: "Battery health (SOH)",
    odometer: "Odometer",
    cell_delta: "Cell delta (Δ)",
    aux_12v: "12V battery",
    range_label: "Range",
    range_sub: "Dashboard estimate",
    cons_30d: "Consumption (30 days)",
    cons_sub_30d: "30-day trip average",
    cons_sub_car: "From dashboard (0 trips yet)",
    cons_sub_default: "Average consumption",
    month_dist: "Driven this month",
    month_chg: "Charged this month",
    trips_word: "trips",
    charges_word: "charges",
    soh_curve: "Long-term SOH curve (%)",
    current: "Current",
    snap_1: "snapshot",
    snap_n: "snapshots",
    soh_empty: "No battery health (SOH) snapshots saved yet.",
    recent_trips: "Recent trips",
    all_trips: "All trips →",
    recent_charges: "Recent charges",
    all_charges: "All charges →",
    date: "Date",
    route: "Route",
    place: "Place",
    no_trips: "No trips saved yet.",
    no_charges: "No charges saved yet.",
    active_dtcs: "Active DTC codes",
    no_dtcs: "No active DTC fault codes.",
    severity: "Severity",
    description: "Description",
    all_months: "All months",
    search_ph: "Search place or note…",
    filter_btn: "Filter",
    export_csv: "Export CSV",
    trips_count: "Trips:",
    total_km: "Total km:",
    energy: "Energy:",
    avg_cons: "Avg. consumption:",
    date_time: "Date & time",
    duration: "Duration",
    from_to: "From → To",
    edit_trip: "Edit trip",
    shown_of: "Showing",
    of: "of",
    prev: "← Previous",
    next: "Next →",
    no_trips_filter: "No trips match the filter.",
    charges_count: "Charges:",
    total_charged: "Total charged:",
    avg_per_charge: "Avg. per charge:",
    max_power: "Max. power:",
    charged: "Charged",
    max_kw: "Max kW",
    avg_kw: "Avg kW",
    max_temp: "Max °C",
    edit_charge: "Edit charge",
    no_charges_filter: "No charges match the filter.",
    map_link: "map",
    chart_range: "Time range:",
    range_7d: "1 week",
    range_14d: "2 weeks",
    range_30d: "1 month",
    range_180d: "6 months",
    range_365d: "1 year",
    range_1825d: "5 years",
    range_all: "All time",
    monthly_cons: "Average monthly consumption",
    monthly_chg: "Charged kWh per month",
    no_monthly: "No monthly data yet.",
    odo_chart: "Odometer history (km)",
    odo_empty: "No odometer records saved yet.",
    chg_chart: "Charging history (kWh)",
    chg_empty: "No charging sessions saved yet.",
    day_1: "day",
    day_n: "days",
    monthly_table: "Monthly summary (click a month for trip details)",
    month: "Month",
    driven_km: "Driven (km)",
    energy_kwh: "Energy (kWh)",
    consumption: "Consumption",
    charged_kwh: "Charged (kWh)",
    no_monthly_table: "No monthly summaries available yet.",
    heatmap_title: "96-cell battery heatmap",
    average: "Average",
    cell: "Cell",
    heatmap_empty: "No cell voltage snapshot synced yet.",
    saved_places: "Saved places",
    places_desc: "Name frequent locations (e.g. Home Wallbox, Work). New trips and charges nearby are labeled automatically.",
    place_name_ph: "Name (e.g. Home Wallbox)",
    radius_ph: "Radius m",
    add_btn: "Add",
    name: "Name",
    type: "Type",
    radius: "Radius",
    delete_btn: "Delete",
    no_places: "No saved places yet.",
    modal_edit_trip: "Edit trip",
    modal_from: "From",
    modal_to: "To",
    modal_from_ph: "e.g. Home",
    modal_to_ph: "e.g. Work",
    modal_note: "Note",
    modal_note_ph: "optional note",
    save_start_gps: "Save start GPS as place",
    save_end_gps: "Save end GPS as place",
    modal_edit_charge: "Edit charge",
    modal_charge_place: "Charging place",
    modal_charge_ph: "e.g. Home Wallbox",
    charge_place_select_ph: "— Select existing place —",
    charge_place_new_opt: "+ Enter new place...",
    modal_charge_note_ph: "e.g. price/kWh, tariff…",
    save_charge_gps: "Save GPS as saved place",
    cancel: "Cancel",
    save: "Save",
    export_failed: "Export failed:",
    error_prefix: "Error:",
    save_failed: "Save failed:",
    fill_from: "Please enter a name in the From field first.",
    fill_to: "Please enter a name in the To field first.",
    fill_place: "Please enter a place name first.",
  },
  cs: {
    place_home: "Doma",
    place_charger: "Nabíječka",
    place_work: "Práce",
    place_general: "Jiné",
    tab_overview: "Přehled",
    tab_trips: "Jízdy",
    tab_charges: "Nabíjení",
    tab_costs: "Náklady",
    tab_charts: "Grafy",
    tab_battery: "Baterie",
    tab_settings: "Nastavení",
    tab_dtc: "Diagnostika",
    dtc_active: "Aktivní",
    dtc_recurring: "Opakované",
    dtc_cleared: "Smazané",
    dtc_total_events: "Celkem událostí",
    dtc_all_ecus: "Všechny ECU",
    dtc_all_events: "Všechny události",
    dtc_search_ph: "Hledat kód, ECU, popis, poznámku…",
    dtc_empty: "Zatím nebyly zaznamenány žádné události DTC.",
    dtc_col_time: "Datum a čas",
    dtc_col_ecu: "ECU / Kód",
    dtc_col_event: "Událost",
    dtc_col_title: "Popis",
    dtc_col_odo: "Tachometr / ECU",
    dtc_col_note: "Poznámka",
    dtc_edit_note: "Upravit poznámku k DTC",
    dtc_confirm_delete: "Smazat tuto událost DTC z historie na serveru?",
    dtc_ev_DETECTED: "Detekováno",
    dtc_ev_CLEARED: "Smazáno",
    dtc_ev_PERSISTED_AFTER_CLEAR: "Přetrvalo",
    dtc_ev_REAPPEARED: "Vrátilo se",
    dtc_ev_RESOLVED_BY_CAR: "Zmizelo samo",
    id_col: "ID",
    copy_id_hint: "Kliknutím zkopírujete celé ID",
    copied_id: "ID zkopírováno",
    merged_segments_fmt: "sloučené segmenty",
    inferred_badge: "Dopočítáno",
    inferred_tooltip: "Dopočítaná chybějící jízda z odometru, stavu baterie a lokace (nebyla nahrána z auta)",
    inferred_window_fmt: "Odhad v okně",
    inferred_of_which: "dopočítáno",
    inferred_modal_hint: "Tato jízda byla dopočítána z odometru, stavu baterie a lokace. Uložením upravíte místa/poznámku, smazáním ji skryjete.",
    discontinuity_badge: "Skok lokace",
    confirm_delete_trip: "Opravdu trvale smazat tuto jízdu?",
    confirm_delete_charge: "Opravdu trvale smazat toto nabíjení?",
    confirm_delete_expense: "Opravdu trvale smazat tento náklad?",
    costs_total_title: "Celkové náklady provozu",
    costs_charging_title: "Náklady na nabíjení",
    costs_service_title: "Servis a údržba",
    costs_per_km_title: "Cena za 1 km",
    costs_averages_title: "Průměry provozu — celkem a za celou dobu",
    costs_km_charging: "Elektřina / km",
    costs_km_service: "Servis / km",
    costs_km_total: "Celkem / km",
    costs_100km_charging: "Elektřina / 100 km",
    costs_100km_total: "Celkem / 100 km",
    costs_avg_kwh_price: "Prům. cena / kWh",
    costs_avg_month_chg: "Prům. měsíc (nabíjení)",
    costs_avg_month_total: "Prům. měsíc (celkem)",
    costs_avg_per_charge: "Průměr na nabití",
    costs_effective_dist: "Ujetá vzdálenost",
    costs_monthly_chart: "Měsíční náklady celkem (CZK)",
    costs_by_category: "Rozpad podle kategorie",
    costs_expenses_title: "Evidence servisu a údržby",
    costs_no_expenses: "Zatím nejsou zapsány žádné servisní náklady.",
    costs_title_ph: "např. Výměna pneu, stěrače…",
    costs_amount_ph: "Částka",
    costs_odo_ph: "Odometr km",
    costs_note_ph: "Volitelná poznámka…",
    costs_edit_expense: "Upravit náklad",
    costs_modal_add_title: "Nový záznam servisu a údržby",
    costs_what: "Co (úkon / položka)",
    costs_where: "Kde (servis / obchod)",
    costs_where_ph: "např. Pneuservis, Renault servis, Auto Kelly…",
    costs_how_much: "Kolik",
    costs_where_col: "Kde",
    costs_converted_preview: "Celkem po přepočtu:",
    costs_cat_charging: "Nabíjení",
    costs_cat_service: "Servis",
    costs_cat_tires: "Pneumatiky",
    costs_cat_insurance: "Pojištění",
    costs_cat_inspection: "STK / Emise",
    costs_cat_accessories: "Doplňky",
    costs_cat_other: "Ostatní",
    costs_records_word: "záznamů",
    costs_month_count_fmt: "měsíců",
    costs_fill_required: "Vyplňte název, datum a platnou částku.",
    costs_save_failed: "Uložení nákladu selhalo:",
    costs_delete_failed: "Smazání selhalo:",
    departure: "Odjezd",
    arrival: "Příjezd",
    pauses: "Pauzy",
    odo_end: "Odometr",
    note_col: "Poznámka",
    outside_temp: "Teplota",
    distance_col: "Vzdálenost",
    speed_col: "Rychlost",
    battery_temp_col: "Baterie",
    energy_col: "Energie",
    provider: "Provider",
    provider_ph: "např. ČEZ, PRE, Ionity",
    price_per_kwh: "Cena / kWh",
    currency: "Měna",
    extra_fee: "Extra poplatek",
    extra_fee_ph: "např. za stání na nabíječce",
    exchange_rate: "Kurz",
    target_currency: "Cílová měna",
    total_cost: "Celková cena",
    converted_total: "Po přepočtu",
    fx_section: "Měnová konverze",
    edit_place: "Upravit místo",
    last_data: "Poslední data:",
    refresh: "Obnovit",
    loading: "Načítám data…",
    light_mode: "Světlý režim",
    dark_mode: "Tmavý režim",
    toggle_theme: "Přepnout motiv",
    toggle_lang: "Jazyk",
    status_charging: "Nabíjí se",
    status_waiting: "Čekám na první data",
    status_idle: "Klidový stav",
    soc_label: "Stav nabití baterie (SoC)",
    charging_chip: "Nabíjení",
    real_soc: "Reálné SoC",
    avail_energy: "Dostupná energie",
    battery_temp: "Teplota baterie",
    hv_voltage: "HV napětí",
    charge_power: "Výkon nab.",
    soh_label: "Zdraví baterie (SOH)",
    odometer: "Tachometr",
    cell_delta: "Rozdíl článků (Δ)",
    aux_12v: "12V baterie",
    range_label: "Dojezd",
    range_sub: "Odhad z palubního počítače",
    cons_30d: "Spotřeba (30 dní)",
    cons_sub_30d: "Průměr z jízd za 30 dní",
    cons_sub_car: "Z palubního počítače (zatím 0 jízd)",
    cons_sub_default: "Průměrná spotřeba",
    month_dist: "Ujeto tento měsíc",
    month_chg: "Nabito tento měsíc",
    trips_word: "jízd",
    charges_word: "nabíjení",
    soh_curve: "Dlouhodobá křivka SOH (%)",
    current: "Aktuálně",
    snap_1: "snímek",
    snap_2: "snímky",
    snap_n: "snímků",
    soh_empty: "Zatím nejsou uloženy žádné snímky zdraví baterie (SOH).",
    recent_trips: "Poslední jízdy",
    all_trips: "Všechny jízdy →",
    recent_charges: "Poslední nabíjení",
    all_charges: "Všechna nabíjení →",
    date: "Datum",
    route: "Trasa",
    place: "Místo",
    no_trips: "Zatím nejsou uloženy žádné jízdy.",
    no_charges: "Zatím nejsou uložena žádná nabíjení.",
    active_dtcs: "Aktivní chybové kódy DTC",
    no_dtcs: "Žádné aktivní chybové kódy DTC.",
    severity: "Závažnost",
    description: "Popis",
    all_months: "Všechny měsíce",
    search_ph: "Hledat místo nebo poznámku…",
    filter_btn: "Filtrovat",
    export_csv: "Export CSV",
    trips_count: "Jízd:",
    total_km: "Celkem km:",
    energy: "Energie:",
    avg_cons: "Prům. spotřeba:",
    date_time: "Datum a čas",
    duration: "Trvání",
    from_to: "Odkud → Kam",
    edit_trip: "Upravit jízdu",
    shown_of: "Zobrazeno",
    of: "z",
    prev: "← Předchozí",
    next: "Další →",
    no_trips_filter: "Žádné jízdy neodpovídají filtru.",
    charges_count: "Nabíjení:",
    total_charged: "Celkem nabito:",
    avg_per_charge: "Průměr na nabití:",
    max_power: "Max. výkon:",
    charged: "Nabito",
    max_kw: "Max kW",
    avg_kw: "Prům kW",
    max_temp: "Max °C",
    edit_charge: "Upravit nabíjení",
    no_charges_filter: "Žádná nabíjení neodpovídají filtru.",
    map_link: "mapa",
    chart_range: "Období grafů:",
    range_7d: "Týden",
    range_14d: "2 týdny",
    range_30d: "Měsíc",
    range_180d: "Půl roku",
    range_365d: "Rok",
    range_1825d: "5 let",
    range_all: "Celá historie",
    monthly_cons: "Průměrná spotřeba po měsících",
    monthly_chg: "Nabité kWh po měsících",
    no_monthly: "Zatím žádná měsíční data.",
    odo_chart: "Vývoj odometru (km)",
    odo_empty: "Zatím nejsou uloženy žádné záznamy odometru.",
    chg_chart: "Historie nabíjení (kWh)",
    chg_empty: "Zatím nejsou uložena žádná nabíjení.",
    day_1: "den",
    day_2: "dny",
    day_n: "dnů",
    monthly_table: "Měsíční tabulka (klepněte na měsíc pro detail jízd)",
    month: "Měsíc",
    driven_km: "Ujeto (km)",
    energy_kwh: "Energie (kWh)",
    consumption: "Spotřeba",
    charged_kwh: "Nabito (kWh)",
    no_monthly_table: "Zatím nejsou k dispozici měsíční souhrny.",
    heatmap_title: "Heatmapa 96 článků baterie",
    average: "Průměr",
    cell: "Článek",
    heatmap_empty: "Žádný snímek napětí článků zatím nebyl synchronizován.",
    saved_places: "Uložená místa",
    places_desc: "Pojmenujte si častá místa (např. Doma Wallbox, Práce). Nové jízdy a nabíjení v okruhu se pak pojmenují automaticky.",
    place_name_ph: "Název (např. Doma Wallbox)",
    radius_ph: "Okruh m",
    add_btn: "Přidat",
    name: "Název",
    type: "Typ",
    radius: "Okruh",
    delete_btn: "Smazat",
    no_places: "Zatím nemáte uložená žádná místa.",
    modal_edit_trip: "Upravit jízdu",
    modal_from: "Odkud",
    modal_to: "Kam",
    modal_from_ph: "např. Doma",
    modal_to_ph: "např. Práce",
    modal_note: "Poznámka",
    modal_note_ph: "volitelná poznámka",
    save_start_gps: "Uložit start GPS jako místo",
    save_end_gps: "Uložit cíl GPS jako místo",
    modal_edit_charge: "Upravit nabíjení",
    modal_charge_place: "Místo nabíjení",
    modal_charge_ph: "např. Doma Wallbox",
    charge_place_select_ph: "— Vybrat existující místo —",
    charge_place_new_opt: "+ Zadat nové místo...",
    modal_charge_note_ph: "např. cena Kč/kWh, tarif…",
    save_charge_gps: "Uložit GPS jako známé místo",
    cancel: "Zrušit",
    save: "Uložit",
    export_failed: "Export selhal:",
    error_prefix: "Chyba:",
    save_failed: "Uložení selhalo:",
    fill_from: "Nejprve vyplňte název pole Odkud.",
    fill_to: "Nejprve vyplňte název pole Kam.",
    fill_place: "Nejprve vyplňte název místa.",
  },
};

function esc(v) {
  return String(v ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

async function copyTextToClipboard(text) {
  if (!text) return false;
  if (typeof navigator !== "undefined" && navigator.clipboard && typeof window !== "undefined" && window.isSecureContext) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch (_) {}
  }
  if (typeof document === "undefined") return false;
  const ta = document.createElement("textarea");
  ta.value = text;
  ta.setAttribute("readonly", "");
  ta.style.cssText = "position:fixed;left:-9999px;top:0;opacity:0";
  document.body.appendChild(ta);
  let ok = false;
  try {
    ta.focus();
    ta.select();
    ta.setSelectionRange(0, text.length);
    ok = Boolean(document.execCommand("copy"));
  } catch (_) {
    ok = false;
  } finally {
    document.body.removeChild(ta);
  }
  return ok;
}

function fmtTs(ms, lang = "en") {
  if (!ms) return "--";
  const d = new Date(ms);
  const pad = (n) => String(n).padStart(2, "0");
  if (lang === "cs") {
    return `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
  }
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function fmtDateShort(ms, lang = "en") {
  if (!ms) return "";
  const d = new Date(ms);
  const pad = (n) => String(n).padStart(2, "0");
  if (lang === "cs") {
    return `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${String(d.getFullYear()).slice(-2)}`;
  }
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

function fmtNum(v, digits = 1, fallback = "--") {
  if (v === null || v === undefined || Number.isNaN(Number(v))) return fallback;
  return Number(v).toFixed(digits);
}

function fmtInt(v, fallback = "--", lang = "en") {
  if (v === null || v === undefined || Number.isNaN(Number(v))) return fallback;
  const sep = lang === "cs" ? "\u202f" : ",";
  return Math.round(Number(v))
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, sep);
}

function mapUrl(lat, lon) {
  if (lat === null || lat === undefined || lon === null || lon === undefined) return null;
  return `https://www.openstreetmap.org/?mlat=${encodeURIComponent(lat)}&mlon=${encodeURIComponent(lon)}#map=16/${encodeURIComponent(lat)}/${encodeURIComponent(lon)}`;
}

function placeCell(name, lat, lon, mapLabel = "map") {
  const url = mapUrl(lat, lon);
  const label = name ? esc(name) : (url ? `${fmtNum(lat, 4)}, ${fmtNum(lon, 4)}` : "--");
  const link = url ? `<a class="map-link" href="${url}" target="_blank" rel="noopener">${esc(mapLabel)}</a>` : "";
  return `${label}${link}`;
}

class ZoeTelemetryApp extends HTMLElement {
  constructor() {
    super();
    this.attachShadow({ mode: "open" });
    this._hass = null;
    this.tab = "overview";
    this.summary = null;
    this.tripsData = { items: [], total: 0, filtered_totals: {}, available_months: [] };
    this.chargesData = { items: [], total: 0, filtered_totals: {}, available_months: [] };
    this.costsData = null;
    this.dtcData = { items: [], ecus: [], stats: { active: 0, recurring: 0, cleared: 0, total: 0 } };
    this.tripFilter = { month: "", q: "", offset: 0, limit: 25 };
    this.chargeFilter = { month: "", q: "", offset: 0, limit: 25 };
    this.dtcFilter = { ecu: "ALL", event_type: "ALL", q: "" };
    this.loading = false;
    this.error = "";
    this.modal = null;
    this._loadedOnce = false;
    this.chartRange = "all";
    try {
      const savedRange = localStorage.getItem("zoe_chart_range");
      if (savedRange && CHART_RANGES.some((r) => r.id === savedRange)) {
        this.chartRange = savedRange;
      }
    } catch (_) {}
  }

  resolveLang() {
    try {
      const saved = localStorage.getItem("zoe_lang");
      if (saved === "en" || saved === "cs") return saved;
    } catch (_) {}
    const attr = (this.getAttribute("default-lang") || "").toLowerCase();
    if (attr === "cs" || attr === "en") return attr;
    const srv = (this.summary && this.summary.default_lang || "").toLowerCase();
    if (srv === "cs" || srv === "en") return srv;
    if (this._hass && typeof this._hass.language === "string") {
      return this._hass.language.toLowerCase().startsWith("cs") ? "cs" : "en";
    }
    return "en";
  }

  t(key) {
    const lang = this.resolveLang();
    return (I18N[lang] && I18N[lang][key]) || (I18N.en[key] ?? key);
  }

  setLang(lang) {
    if (lang !== "en" && lang !== "cs") return;
    try { localStorage.setItem("zoe_lang", lang); } catch (_) {}
    if (!this.hasAttribute("embedded-ha") && typeof document !== "undefined") {
      document.documentElement.setAttribute("lang", lang);
    }
    this.render();
  }

  setChartRange(rangeId) {
    if (!CHART_RANGES.some((r) => r.id === rangeId)) return;
    this.chartRange = rangeId;
    try { localStorage.setItem("zoe_chart_range", rangeId); } catch (_) {}
    this.render();
  }

  filterByRange(pts) {
    const range = CHART_RANGES.find((r) => r.id === this.chartRange);
    if (!range || !range.days) return pts || [];
    const cutoff = Date.now() - range.days * 86400000;
    return (pts || []).filter((p) => p && Number(p.timestamp_ms || 0) >= cutoff);
  }

  filterMonthsByRange(months) {
    const range = CHART_RANGES.find((r) => r.id === this.chartRange);
    if (!range || !range.days) return months || [];
    const d = new Date(Date.now() - range.days * 86400000);
    const cutoffMonth = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
    return (months || []).filter((m) => m && m.month >= cutoffMonth);
  }

  set hass(value) {
    this._hass = value;
    if (!this._loadedOnce && this.isConnected) {
      this._loadedOnce = true;
      this.refreshAll();
    }
  }

  connectedCallback() {
    if (!this.hasAttribute("data-theme")) {
      let theme = "light";
      try {
        const saved = localStorage.getItem("zoe_theme");
        if (saved === "dark" || saved === "light") {
          theme = saved;
        } else if (window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches) {
          theme = "dark";
        }
      } catch (_) {}
      this.setAttribute("data-theme", theme);
    }
    this._syncDocumentTheme(this.getAttribute("data-theme") || "light");
    this.render();
    if (!this._loadedOnce) {
      this._loadedOnce = true;
      this.refreshAll();
    }
  }

  _syncDocumentTheme(theme) {
    if (!this.hasAttribute("embedded-ha") && typeof document !== "undefined") {
      document.documentElement.setAttribute("data-theme", theme);
    }
  }

  toggleTheme() {
    const next = this.getAttribute("data-theme") === "dark" ? "light" : "dark";
    this.setAttribute("data-theme", next);
    this._syncDocumentTheme(next);
    try { localStorage.setItem("zoe_theme", next); } catch (_) {}
    this.render();
  }

  async api(method, path, body) {
    if (this._hass && typeof this._hass.callApi === "function") {
      return await this._hass.callApi(method, `zoe_panel/${path}`, body);
    }
    const opts = { method, headers: {} };
    if (body !== undefined) {
      opts.headers["Content-Type"] = "application/json";
      opts.body = JSON.stringify(body);
    }
    const resp = await fetch(`/api/v1/${path}`, opts);
    if (!resp.ok) {
      throw new Error(`HTTP ${resp.status}`);
    }
    return await resp.json();
  }

  async downloadCsv(kind) {
    const path = `export/${kind}.csv`;
    try {
      let blob;
      if (this._hass && typeof this._hass.fetchWithAuth === "function") {
        const resp = await this._hass.fetchWithAuth(`/api/zoe_panel/${path}`);
        if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
        blob = await resp.blob();
      } else {
        const resp = await fetch(`/api/v1/${path}`);
        if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
        blob = await resp.blob();
      }
      const a = document.createElement("a");
      a.href = URL.createObjectURL(blob);
      a.download = `zoe_${kind}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(a.href), 1500);
    } catch (e) {
      this.error = `${this.t("export_failed")} ${e.message}`;
      this.render();
    }
  }

  async refreshAll() {
    this.loading = true;
    this.error = "";
    this.render();
    try {
      this.summary = await this.api("GET", "summary");
      if (this.tab === "trips") await this.loadTrips(false);
      if (this.tab === "charges") await this.loadCharges(false);
      if (this.tab === "costs") await this.loadCosts(false);
      if (this.tab === "dtc") await this.loadDtc(false);
    } catch (e) {
      this.error = `Chyba načtení dat: ${e.message}`;
    } finally {
      this.loading = false;
      this.render();
    }
  }

  async loadTrips(rerender = true) {
    const p = new URLSearchParams();
    if (this.tripFilter.month) p.set("month", this.tripFilter.month);
    if (this.tripFilter.q) p.set("q", this.tripFilter.q);
    p.set("limit", String(this.tripFilter.limit));
    p.set("offset", String(this.tripFilter.offset));
    this.tripsData = await this.api("GET", `trips?${p.toString()}`);
    if (rerender) this.render();
  }

  async loadCharges(rerender = true) {
    const p = new URLSearchParams();
    if (this.chargeFilter.month) p.set("month", this.chargeFilter.month);
    if (this.chargeFilter.q) p.set("q", this.chargeFilter.q);
    p.set("limit", String(this.chargeFilter.limit));
    p.set("offset", String(this.chargeFilter.offset));
    this.chargesData = await this.api("GET", `charges?${p.toString()}`);
    if (rerender) this.render();
  }

  async loadCosts(rerender = true) {
    this.costsData = await this.api("GET", "costs");
    if (rerender) this.render();
  }

  async loadDtc(rerender = true) {
    const p = new URLSearchParams();
    if (this.dtcFilter.ecu && this.dtcFilter.ecu !== "ALL") p.set("ecu", this.dtcFilter.ecu);
    if (this.dtcFilter.event_type && this.dtcFilter.event_type !== "ALL") p.set("event_type", this.dtcFilter.event_type);
    if (this.dtcFilter.q) p.set("q", this.dtcFilter.q);
    p.set("limit", "200");
    this.dtcData = await this.api("GET", `dtc-events?${p.toString()}`);
    if (rerender) this.render();
  }

  async switchTab(tab) {
    this.tab = tab;
    this.error = "";
    this.render();
    try {
      if (tab === "trips") await this.loadTrips();
      if (tab === "charges") await this.loadCharges();
      if (tab === "costs") await this.loadCosts();
      if (tab === "dtc") await this.loadDtc();
      if (tab === "overview" || tab === "months" || tab === "battery") {
        this.summary = await this.api("GET", "summary");
        this.render();
      }
    } catch (e) {
      this.error = `${this.t("error_prefix")} ${e.message}`;
      this.render();
    }
  }

  resolveStatusPill() {
    const d = this.summary || {};
    const ls = d.latest_sample || {};
    const chargePwr = Number(ls.charging_power_kw || 0);
    const label = String(d.charge_label || "").trim();
    if (chargePwr > 0.2 || /nabíj/i.test(label)) {
      return {
        cls: "pill-accent",
        text: chargePwr > 0.2 ? `${this.t("status_charging")} (${fmtNum(chargePwr, 1)} kW)` : this.t("status_charging"),
      };
    }
    if (!ls.timestamp_ms) {
      return { cls: "pill-muted", text: this.t("status_waiting") };
    }
    if (this.resolveLang() === "cs" && label && !/bez dat/i.test(label)) {
      return { cls: "pill-ok", text: label };
    }
    return { cls: "pill-ok", text: this.t("status_idle") };
  }

  renderTimeSeriesSvg({
    pts,
    valueKey,
    gradId,
    color,
    ariaLabel,
    emptyText,
    padL = 48,
    minFloor = 0,
    maxCeil = null,
    formatY,
    formatTip,
  }) {
    const valid = (pts || []).filter((p) => p && p[valueKey] !== null && p[valueKey] !== undefined);
    if (!valid.length) {
      return `<div class="empty">${ICONS.info}<span>${esc(emptyText)}</span></div>`;
    }

    const w = 680;
    const h = 190;
    const padR = 20;
    const padT = 18;
    const padB = 34;
    const innerW = w - padL - padR;
    const innerH = h - padT - padB;

    const vals = valid.map((p) => Number(p[valueKey]));
    const rawMin = Math.min(...vals);
    const rawMax = Math.max(...vals);
    const diff = rawMax - rawMin;
    const padVal = diff > 0 ? Math.max(diff * 0.2, 0.5) : Math.max(Math.abs(rawMax) * 0.02, 2);
    let minY = rawMin - padVal;
    let maxY = rawMax + padVal;
    if (minFloor !== null && minFloor !== undefined) minY = Math.max(minFloor, minY);
    if (maxCeil !== null && maxCeil !== undefined) maxY = Math.min(maxCeil, maxY);
    if (maxY <= minY) maxY = minY + 1;
    const spanY = maxY - minY;
    const midY = (minY + maxY) / 2;

    const yOf = (v) => padT + (1 - (v - minY) / spanY) * innerH;
    const xOf = (i) =>
      valid.length === 1
        ? padL + innerW / 2
        : padL + (i / (valid.length - 1)) * innerW;

    const yTicks = [maxY, midY, minY]
      .map((v) => {
        const y = yOf(v).toFixed(1);
        return `
          <line x1="${padL}" y1="${y}" x2="${w - padR}" y2="${y}" stroke="var(--z-border)" stroke-width="1" stroke-dasharray="3 4"/>
          <text x="${padL - 8}" y="${(Number(y) + 4).toFixed(1)}" text-anchor="end" fill="var(--z-text-muted)" font-size="11">${esc(formatY(v))}</text>`;
      })
      .join("");

    const xy = valid.map((p, i) => ({ x: xOf(i), y: yOf(Number(p[valueKey])), p }));
    const linePoints =
      xy.length === 1
        ? `${padL},${xy[0].y.toFixed(1)} ${w - padR},${xy[0].y.toFixed(1)}`
        : xy.map((pt) => `${pt.x.toFixed(1)},${pt.y.toFixed(1)}`).join(" ");
    const baseY = (padT + innerH).toFixed(1);
    const areaPoints =
      xy.length === 1
        ? `${padL},${xy[0].y.toFixed(1)} ${w - padR},${xy[0].y.toFixed(1)} ${w - padR},${baseY} ${padL},${baseY}`
        : `${xy[0].x.toFixed(1)},${baseY} ${linePoints} ${xy[xy.length - 1].x.toFixed(1)},${baseY}`;

    const showEvery = Math.max(1, Math.ceil(xy.length / 6));
    const xTicks = xy
      .map((pt, i) => {
        if (xy.length > 1 && i !== 0 && i !== xy.length - 1 && i % showEvery !== 0) return "";
        const label = fmtDateShort(pt.p.timestamp_ms, this.resolveLang());
        if (!label) return "";
        const anchor = xy.length === 1 ? "middle" : i === 0 ? "start" : i === xy.length - 1 ? "end" : "middle";
        return `<text x="${pt.x.toFixed(1)}" y="${h - 10}" text-anchor="${anchor}" fill="var(--z-text-muted)" font-size="11">${esc(label)}</text>`;
      })
      .join("");

    const dots = xy
      .map((pt) => {
        const tip = formatTip(pt.p);
        return `<circle cx="${pt.x.toFixed(1)}" cy="${pt.y.toFixed(1)}" r="4.2" fill="${color}" stroke="var(--z-surface)" stroke-width="2"><title>${esc(tip)}</title></circle>`;
      })
      .join("");

    return `
      <div class="chart-wrap">
        <svg viewBox="0 0 ${w} ${h}" role="img" aria-label="${esc(ariaLabel)}">
          <defs>
            <linearGradient id="${esc(gradId)}" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stop-color="${color}" stop-opacity="0.22"/>
              <stop offset="100%" stop-color="${color}" stop-opacity="0.01"/>
            </linearGradient>
          </defs>
          ${yTicks}
          <polygon points="${areaPoints}" fill="url(#${esc(gradId)})"/>
          <polyline fill="none" stroke="${color}" stroke-width="2.5" stroke-linejoin="round" stroke-linecap="round" points="${linePoints}"/>
          ${dots}
          ${xTicks}
        </svg>
      </div>`;
  }

  renderSohSvg(filteredPts) {
    const lang = this.resolveLang();
    const rawPts = filteredPts !== undefined ? filteredPts : ((this.summary && this.summary.soh_history) || []);
    return this.renderTimeSeriesSvg({
      pts: rawPts,
      valueKey: "soh",
      gradId: "sohGrad",
      color: "var(--z-ok)",
      ariaLabel: this.t("soh_curve"),
      emptyText: this.t("soh_empty"),
      padL: 44,
      minFloor: 0,
      maxCeil: 100,
      formatY: (v) => `${Math.round(v)} %`,
      formatTip: (p) => {
        const odo = p.odometer_km ? ` (${fmtInt(p.odometer_km, "--", lang)} km)` : "";
        return `${fmtTs(p.timestamp_ms, lang)} — ${fmtNum(p.soh, 0)} %${odo}`;
      },
    });
  }

  renderOdometerSvg(filteredPts) {
    const lang = this.resolveLang();
    const rawPts = filteredPts !== undefined ? filteredPts : ((this.summary && this.summary.odometer_history) || []);
    return this.renderTimeSeriesSvg({
      pts: rawPts,
      valueKey: "odometer_km",
      gradId: "odoGrad",
      color: "var(--z-accent)",
      ariaLabel: this.t("odo_chart"),
      emptyText: this.t("odo_empty"),
      padL: 64,
      minFloor: 0,
      maxCeil: null,
      formatY: (v) => `${fmtInt(v, "--", lang)} km`,
      formatTip: (p) => `${fmtTs(p.timestamp_ms, lang)} — ${fmtInt(p.odometer_km, "--", lang)} km`,
    });
  }

  renderChargeHistorySvg(filteredPts) {
    const lang = this.resolveLang();
    const rawPts = filteredPts !== undefined ? filteredPts : ((this.summary && this.summary.charge_history) || []);
    return this.renderTimeSeriesSvg({
      pts: rawPts,
      valueKey: "charged_kwh",
      gradId: "chgGrad",
      color: "var(--z-ok)",
      ariaLabel: this.t("chg_chart"),
      emptyText: this.t("chg_empty"),
      padL: 52,
      minFloor: 0,
      maxCeil: null,
      formatY: (v) => `${fmtNum(v, 1)} kWh`,
      formatTip: (p) => {
        const soc = (p.start_soc !== null && p.start_soc !== undefined && p.end_soc !== null && p.end_soc !== undefined)
          ? ` (${fmtNum(p.start_soc, 0)}→${fmtNum(p.end_soc, 0)} %)`
          : "";
        const place = p.place ? ` • ${p.place}` : "";
        return `${fmtTs(p.timestamp_ms, lang)} — ${fmtNum(p.charged_kwh, 2)} kWh${soc}${place}`;
      },
    });
  }

  renderBarChart(rows, key, color, unit) {
    const data = [...rows].reverse().slice(-12);
    if (!data.length) return `<div class="empty">${ICONS.info}<span>${esc(this.t("no_monthly"))}</span></div>`;
    const maxVal = Math.max(...data.map((r) => Number(r[key] || 0)), 1);
    const w = 580;
    const h = 175;
    const padL = 16;
    const padR = 16;
    const padT = 24;
    const padB = 30;
    const innerW = w - padL - padR;
    const innerH = h - padT - padB;
    const step = innerW / data.length;
    const barW = Math.max(16, Math.min(44, Math.floor(step) - 10));
    const isCons = key.includes("cons");

    const grid = [0.5, 1]
      .map((f) => {
        const y = (padT + innerH * (1 - f)).toFixed(1);
        return `<line x1="${padL}" y1="${y}" x2="${w - padR}" y2="${y}" stroke="var(--z-border)" stroke-width="1" stroke-dasharray="3 4"/>`;
      })
      .join("");

    const bars = data
      .map((r, idx) => {
        const val = Number(r[key] || 0);
        const bh = val > 0 ? Math.max(4, Math.round((val / maxVal) * innerH)) : 2;
        const x = Math.round(padL + idx * step + (step - barW) / 2);
        const y = padT + innerH - bh;
        const mLabel = String(r.month || "").slice(2);
        const valText = val > 0 ? fmtNum(val, isCons ? 1 : 0) : "";
        return `
          <g>
            <title>${esc(r.month)}: ${fmtNum(val, isCons ? 1 : 2)} ${esc(unit)}</title>
            <rect x="${x}" y="${y}" width="${barW}" height="${bh}" rx="4" fill="${color}" fill-opacity="${val > 0 ? "0.9" : "0.25"}"/>
            <text x="${x + barW / 2}" y="${y - 6}" text-anchor="middle" fill="var(--z-text)" font-size="11" font-weight="600">${valText}</text>
            <text x="${x + barW / 2}" y="${h - 10}" text-anchor="middle" fill="var(--z-text-muted)" font-size="11">${esc(mLabel)}</text>
          </g>`;
      })
      .join("");

    return `
      <div class="chart-wrap">
        <svg viewBox="0 0 ${w} ${h}" role="img" aria-label="${esc(unit)}">
          <line x1="${padL}" y1="${padT + innerH}" x2="${w - padR}" y2="${padT + innerH}" stroke="var(--z-border)" stroke-width="1"/>
          ${grid}
          ${bars}
        </svg>
      </div>
      <div class="chart-caption">Jednotka: ${esc(unit)}</div>`;
  }

  renderOverview() {
    const d = this.summary || {};
    const ls = d.latest_sample || {};
    const lsn = d.latest_snapshot || {};
    const cm = d.current_month || {};

    const soc = ls.soc;
    const socNum = soc !== null && soc !== undefined ? Math.max(0, Math.min(100, Number(soc))) : 0;
    const socCls = soc === null || soc === undefined ? "" : socNum < 20 ? "crit" : socNum < 40 ? "warn" : "ok";
    const socFill = socNum < 20 ? "fill-crit" : socNum < 40 ? "fill-warn" : "fill-ok";

    const soh = lsn.soh ?? ls.soh;
    const sohNum = soh !== null && soh !== undefined ? Math.max(0, Math.min(100, Number(soh))) : 0;
    const sohCls = soh === null || soh === undefined ? "" : sohNum < 65 ? "warn" : "ok";
    const sohFill = sohNum < 65 ? "fill-warn" : "fill-ok";

    const aux = ls.aux_12v ?? lsn.aux_12v;
    const auxCls = aux === null || aux === undefined ? "" : Number(aux) < 12.0 ? "crit" : Number(aux) < 12.3 ? "warn" : "ok";

    const imb = lsn.cell_imbalance_mv;
    const imbCls = imb === null || imb === undefined ? "" : Number(imb) > 50 ? "crit" : Number(imb) > 25 ? "warn" : "ok";
    const imbPill =
      imb === null || imb === undefined
        ? ""
        : Number(imb) > 50
          ? `<span class="pill pill-crit" style="padding:1px 7px;font-size:10.5px;">Kritický</span>`
          : Number(imb) > 25
            ? `<span class="pill pill-warn" style="padding:1px 7px;font-size:10.5px;">Zvýšený</span>`
            : `<span class="pill pill-ok" style="padding:1px 7px;font-size:10.5px;">OK</span>`;

    const odo = ls.odometer_km ?? lsn.odometer_km;
    const realSoc = ls.real_soc;
    const availKwh = ls.avail_energy_kwh ?? lsn.avail_energy_kwh;
    const batTemp = ls.battery_temp_avg ?? ls.battery_temp ?? lsn.battery_temp;
    const hvVolt = ls.hv_voltage;
    const chgKw = ls.charging_power_kw;
    const consVal = d.avg_consumption_30d ?? ls.avg_consumption_kwh100;
    const lang = this.resolveLang();
    const snapWord = (n) => (lang === "cs" ? (n === 1 ? this.t("snap_1") : n < 5 ? this.t("snap_2") : this.t("snap_n")) : (n === 1 ? this.t("snap_1") : this.t("snap_n")));
    const consSub =
      d.avg_consumption_30d !== null && d.avg_consumption_30d !== undefined
        ? this.t("cons_sub_30d")
        : ls.avg_consumption_kwh100 !== null && ls.avg_consumption_kwh100 !== undefined
          ? this.t("cons_sub_car")
          : this.t("cons_sub_default");

    const trips = (d.recent_trips || []).slice(0, 5);
    const charges = (d.recent_charges || []).slice(0, 5);
    const dtcs = lsn.active_dtcs || [];
    const sohPts = ((d.soh_history || []).filter((p) => p && p.soh !== null && p.soh !== undefined));

    return `
      <div class="card hero-card">
        <div class="hero-soc-block">
          <div class="hero-soc-top">
            <span class="hero-label">${this.t("soc_label")}</span>
            ${chgKw && Number(chgKw) > 0.2 ? `<span class="pill pill-accent"><span class="pill-dot"></span>${this.t("charging_chip")} ${fmtNum(chgKw, 1)} kW</span>` : ""}
          </div>
          <div class="hero-soc-value ${socCls}">${fmtNum(soc, 1)}<span class="hero-soc-unit">%</span></div>
          <div class="progress-track">
            <div class="progress-fill ${socFill}" style="width:${soc !== null && soc !== undefined ? socNum.toFixed(1) : 0}%;"></div>
          </div>
          <div class="hero-chips">
            ${realSoc !== null && realSoc !== undefined ? `<span class="chip">${this.t("real_soc")}: <strong>${fmtNum(realSoc, 1)} %</strong></span>` : ""}
            ${availKwh !== null && availKwh !== undefined ? `<span class="chip">${this.t("avail_energy")}: <strong>${fmtNum(availKwh, 2)} kWh</strong></span>` : ""}
            ${batTemp !== null && batTemp !== undefined ? `<span class="chip">${this.t("battery_temp")}: <strong>${fmtNum(batTemp, 0)} °C</strong></span>` : ""}
            ${hvVolt !== null && hvVolt !== undefined ? `<span class="chip">${this.t("hv_voltage")}: <strong>${fmtNum(hvVolt, 1)} V</strong></span>` : ""}
            ${chgKw && Number(chgKw) > 0 ? `<span class="chip">${this.t("charge_power")}: <strong>${fmtNum(chgKw, 1)} kW</strong></span>` : ""}
          </div>
        </div>

        <div class="hero-vitals">
          <div class="vital">
            <span class="vital-label">${this.t("soh_label")}</span>
            <div class="vital-value ${sohCls}">${fmtNum(soh, 0)}<span class="vital-unit">%</span></div>
            <div class="progress-track" style="height:6px;margin-top:2px;">
              <div class="progress-fill sm ${sohFill}" style="width:${soh !== null && soh !== undefined ? sohNum.toFixed(0) : 0}%;"></div>
            </div>
          </div>
          <div class="vital">
            <span class="vital-label">${this.t("odometer")}</span>
            <div class="vital-value">${fmtInt(odo, "--", lang)}<span class="vital-unit">km</span></div>
          </div>
          <div class="vital">
            <span class="vital-label">${this.t("cell_delta")}</span>
            <div class="vital-value ${imbCls}">${fmtNum(imb, 0)}<span class="vital-unit">mV</span>${imbPill}</div>
          </div>
          <div class="vital">
            <span class="vital-label">${this.t("aux_12v")}</span>
            <div class="vital-value ${auxCls}">${fmtNum(aux, 2)}<span class="vital-unit">V</span></div>
          </div>
        </div>
      </div>

      <div class="kpi-grid">
        <div class="kpi-card">
          <div class="kpi-top">
            <span class="kpi-label">${this.t("range_label")}</span>
            <span class="kpi-icon icon-accent">${ICONS.trips}</span>
          </div>
          <div class="kpi-val">${fmtInt(ls.range_km, "--", lang)}<span class="kpi-unit">km</span></div>
          <div class="kpi-sub">${this.t("range_sub")}</div>
        </div>

        <div class="kpi-card">
          <div class="kpi-top">
            <span class="kpi-label">${this.t("cons_30d")}</span>
            <span class="kpi-icon icon-warn">${ICONS.gauge}</span>
          </div>
          <div class="kpi-val blue">${fmtNum(consVal, 1)}<span class="kpi-unit">kWh/100km</span></div>
          <div class="kpi-sub">${consSub}</div>
        </div>

        <div class="kpi-card">
          <div class="kpi-top">
            <span class="kpi-label">${this.t("month_dist")}</span>
            <span class="kpi-icon icon-muted">${ICONS.months}</span>
          </div>
          <div class="kpi-val">${fmtNum(cm.distance_km, 1)}<span class="kpi-unit">km</span></div>
          <div class="kpi-sub">${cm.trip_count || 0} ${this.t("trips_word")}</div>
        </div>

        <div class="kpi-card">
          <div class="kpi-top">
            <span class="kpi-label">${this.t("month_chg")}</span>
            <span class="kpi-icon icon-ok">${ICONS.charges}</span>
          </div>
          <div class="kpi-val blue">${fmtNum(cm.charged_kwh, 2)}<span class="kpi-unit">kWh</span></div>
          <div class="kpi-sub">${cm.charge_count || 0} ${this.t("charges_word")}</div>
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <h2>${ICONS.heart}<span>${this.t("soh_curve")}</span></h2>
          ${soh !== null && soh !== undefined ? `<span class="badge">${this.t("current")}: ${fmtNum(soh, 0)} % • ${sohPts.length} ${snapWord(sohPts.length)}</span>` : ""}
        </div>
        ${this.renderSohSvg()}
      </div>

      <div class="two-col">
        <div class="card">
          <div class="card-head">
            <h2>${ICONS.trips}<span>${this.t("recent_trips")} (${(d.totals || {}).trip_count || 0})</span></h2>
            <button class="btn btn-sm" data-goto="trips">${this.t("all_trips")}</button>
          </div>
          ${trips.length ? `
            <div class="table-wrap"><table>
              <thead><tr><th>${this.t("date")}</th><th>${this.t("route")}</th><th>km</th><th>kWh/100</th></tr></thead>
              <tbody>${trips.map((t) => {
                const winTip = `${this.t("inferred_window_fmt")}: ${fmtTs(t.start_time_ms, lang)} – ${fmtTs(t.end_time_ms, lang)}`;
                const dateCell = (t.is_inferred || t.time_estimated)
                  ? `<span style="color:var(--z-text-muted);" title="${esc(winTip)}">—</span>`
                  : fmtTs(t.start_time_ms, lang);
                return `
                <tr class="${t.is_inferred ? "trip-inferred" : ""}">
                  <td>${dateCell}</td>
                  <td>${esc(t.resolved_start_place || "?")} → ${esc(t.resolved_end_place || "?")}${t.is_inferred ? ` <span class="badge badge-inferred" title="${esc(this.t("inferred_tooltip"))}">${esc(this.t("inferred_badge"))}</span>` : ""}</td>
                  <td><strong>${fmtNum(t.distance_km, 1)}</strong></td>
                  <td class="blue"><strong>${t.avg_consumption_kwh100 !== null && t.avg_consumption_kwh100 !== undefined ? fmtNum(t.avg_consumption_kwh100, 1) : "—"}</strong></td>
                </tr>`;
              }).join("")}
              </tbody>
            </table></div>` : `<div class="empty">${ICONS.info}<span>${this.t("no_trips")}</span></div>`}
        </div>

        <div class="card">
          <div class="card-head">
            <h2>${ICONS.charges}<span>${this.t("recent_charges")} (${(d.totals || {}).charge_count || 0})</span></h2>
            <button class="btn btn-sm" data-goto="charges">${this.t("all_charges")}</button>
          </div>
          ${charges.length ? `
            <div class="table-wrap"><table>
              <thead><tr><th>${this.t("date")}</th><th>${this.t("place")}</th><th>SoC</th><th>kWh</th></tr></thead>
              <tbody>${charges.map((c) => `
                <tr>
                  <td>${fmtTs(c.start_time_ms, lang)}</td>
                  <td>${esc(c.resolved_place || "--")}</td>
                  <td>${fmtNum(c.start_soc, 0)}→${fmtNum(c.end_soc, 0)} %</td>
                  <td class="blue"><strong>${fmtNum(c.charged_kwh, 2)}</strong></td>
                </tr>`).join("")}
              </tbody>
            </table></div>` : `<div class="empty">${ICONS.info}<span>${this.t("no_charges")}</span></div>`}
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <h2>${dtcs.length ? ICONS.alert : ICONS.check}<span>${this.t("active_dtcs")} (${dtcs.length})</span></h2>
        </div>
        ${dtcs.length ? `
          <div class="table-wrap"><table>
            <thead><tr><th>ECU</th><th>Code</th><th>${this.t("severity")}</th><th>${this.t("description")}</th></tr></thead>
            <tbody>${dtcs.map((x) => `
              <tr>
                <td><strong>${esc(x.ecu)}</strong></td>
                <td class="mono">${esc(x.code)}</td>
                <td><span class="pill ${String(x.severity || "").toLowerCase().includes("crit") ? "pill-crit" : "pill-warn"}">${esc(x.severity)}</span></td>
                <td>${esc(x.titleCs)}</td>
              </tr>`).join("")}
            </tbody>
          </table></div>` : `<div class="status-banner status-banner-ok">${ICONS.check}<span>${this.t("no_dtcs")}</span></div>`}
      </div>
    `;
  }

  renderTrips() {
    const lang = this.resolveLang();
    const mapLbl = this.t("map_link");
    const td = this.tripsData || { items: [], total: 0, filtered_totals: {}, available_months: [] };
    const ft = td.filtered_totals || {};
    const months = td.available_months || [];
    const items = td.items || [];
    const pageStart = td.total ? this.tripFilter.offset + 1 : 0;
    const pageEnd = Math.min(this.tripFilter.offset + items.length, td.total);

    return `
      <div class="card">
        <div class="toolbar">
          <select id="trip-month">
            <option value="">${this.t("all_months")}</option>
            ${months.map((m) => `<option value="${esc(m)}" ${m === this.tripFilter.month ? "selected" : ""}>${esc(m)}</option>`).join("")}
          </select>
          <input id="trip-q" type="text" placeholder="${this.t("search_ph")}" value="${esc(this.tripFilter.q)}" style="min-width:220px;" />
          <button class="btn btn-primary" id="trip-apply">${this.t("filter_btn")}</button>
          <button class="btn" id="trip-export">${ICONS.download}<span>${this.t("export_csv")}</span></button>
        </div>

        <div class="summary-bar">
          <div><span>${this.t("trips_count")} </span><strong>${ft.count || 0}</strong>${ft.inferred_count > 0 ? ` <span class="badge badge-inferred" title="${esc(this.t("inferred_tooltip"))}">${ft.inferred_count} ${esc(this.t("inferred_of_which"))}</span>` : ""}</div>
          <div><span>${this.t("total_km")} </span><strong>${fmtNum(ft.distance_km, 1)}</strong></div>
          <div><span>${this.t("energy")} </span><strong>${fmtNum(ft.energy_used_kwh, 2)} kWh</strong></div>
          <div><span>${this.t("avg_cons")} </span><strong class="blue">${fmtNum(ft.avg_consumption_kwh100, 1)} kWh/100km</strong></div>
        </div>

        ${items.length ? `
          <div class="table-wrap"><table>
            <thead>
              <tr>
                <th>${this.t("id_col")}</th>
                <th>${this.t("departure")}</th>
                <th>${this.t("arrival")}</th>
                <th>${this.t("duration")}</th>
                <th>${this.t("pauses")}</th>
                <th>${this.t("from_to")}</th>
                <th>${this.t("distance_col")}</th>
                <th>SoC</th>
                <th>${this.t("energy_col")}</th>
                <th>${this.t("consumption")}</th>
                <th>${this.t("speed_col")}</th>
                <th>${this.t("battery_temp_col")}</th>
                <th>${this.t("outside_temp")}</th>
                <th>${this.t("odo_end")}</th>
                <th>${this.t("note_col")}</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              ${items.map((t) => {
                const shortId = t.short_id || `T-${String(t.id || "").slice(0, 8)}`;
                const idTip = t.is_inferred
                  ? `${t.id}\n${this.t("inferred_tooltip")}${t.inferred_basis ? ` (${t.inferred_basis})` : ""}\n${this.t("copy_id_hint")}`
                  : (t.merged_ids && t.merged_ids.length > 1
                    ? `${t.id}\n(${this.t("merged_segments_fmt")}: ${t.merged_ids.join(", ")})\n${this.t("copy_id_hint")}`
                    : `${t.id}\n${this.t("copy_id_hint")}`);
                const winTip = `${this.t("inferred_window_fmt")}: ${fmtTs(t.start_time_ms, lang)} – ${fmtTs(t.end_time_ms, lang)}`;
                const isInfTime = Boolean(t.is_inferred || t.time_estimated);
                const startCell = isInfTime
                  ? `<span style="color:var(--z-text-muted);" title="${esc(winTip)}">—</span>`
                  : fmtTs(t.start_time_ms, lang);
                const endCell = isInfTime
                  ? `<span style="color:var(--z-text-muted);" title="${esc(winTip)}">—</span>`
                  : fmtTs(t.end_time_ms, lang);
                return `
                <tr class="${t.is_inferred ? "trip-inferred" : ""}">
                  <td>
                    <button class="badge mono" data-copy-id="${esc(t.id)}" title="${esc(idTip)}" style="cursor:pointer;">${esc(shortId)}</button>
                    ${t.is_inferred ? `<div style="margin-top:3px;"><span class="badge badge-inferred" title="${esc(this.t("inferred_tooltip"))}">${esc(this.t("inferred_badge"))}</span></div>` : ""}
                  </td>
                  <td>${startCell}</td>
                  <td>${endCell}</td>
                  <td>${t.duration_min !== null && t.duration_min !== undefined ? `${t.duration_min} min` : "—"}</td>
                  <td>${t.pause_min ? `<span class="badge">${t.pause_min} min</span>` : "—"}</td>
                  <td>
                    <div>${placeCell(t.resolved_start_place, t.start_lat, t.start_lon, mapLbl)}${t.route_discontinuity ? ` <span class="badge badge-inferred">${esc(this.t("discontinuity_badge"))}</span>` : ""}</div>
                    <div style="color:var(--z-text-muted);">→ ${placeCell(t.resolved_end_place, t.end_lat, t.end_lon, mapLbl)}</div>
                  </td>
                  <td><strong>${t.distance_km !== null && t.distance_km !== undefined ? fmtNum(t.distance_km, 1) : "—"}</strong> <span style="font-size:11px;color:var(--z-text-muted);">km</span></td>
                  <td>${t.start_soc !== null && t.start_soc !== undefined ? fmtNum(t.start_soc, 0) : "—"}→${t.end_soc !== null && t.end_soc !== undefined ? fmtNum(t.end_soc, 0) : "—"} %</td>
                  <td>${t.energy_used_kwh !== null && t.energy_used_kwh !== undefined ? `${fmtNum(t.energy_used_kwh, 2)} <span style="font-size:11px;color:var(--z-text-muted);">kWh</span>` : "—"}</td>
                  <td class="blue">${t.avg_consumption_kwh100 !== null && t.avg_consumption_kwh100 !== undefined ? `<strong>${fmtNum(t.avg_consumption_kwh100, 1)}</strong> <span style="display:inline-flex;flex-direction:column;vertical-align:middle;font-size:9px;line-height:1;color:var(--z-text-muted);text-align:center;margin-left:2px;"><span style="border-bottom:1px solid currentColor;padding-bottom:1px;">kWh</span><span>100</span></span>` : "—"}</td>
                  <td>${t.avg_speed_kmh !== null && t.avg_speed_kmh !== undefined ? `${fmtNum(t.avg_speed_kmh, 0)} <span style="font-size:11px;color:var(--z-text-muted);">km/h</span>` : "—"}</td>
                  <td>${t.avg_battery_temp !== null && t.avg_battery_temp !== undefined ? `${fmtNum(t.avg_battery_temp, 0)} °C` : "—"}</td>
                  <td>${t.avg_outside_temp !== null && t.avg_outside_temp !== undefined ? `${fmtNum(t.avg_outside_temp, 0)} °C` : "—"}</td>
                  <td>${fmtInt(t.end_odometer_km, "—", lang)} <span style="font-size:11px;color:var(--z-text-muted);">km</span></td>
                  <td>${t.note ? `<div class="note" style="max-width:140px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;cursor:help;" title="${esc(t.note)}">${esc(t.note)}</div>` : "—"}</td>
                  <td><button class="btn btn-icon" data-edit-trip="${esc(t.id)}" title="${this.t("edit_trip")}" aria-label="${this.t("edit_trip")}">${ICONS.edit}</button></td>
                </tr>`;
              }).join("")}
            </tbody>
          </table></div>
          <div class="pager">
            <div>${this.t("shown_of")} ${pageStart}–${pageEnd} ${this.t("of")} ${td.total}</div>
            <div style="display:flex;gap:6px;">
              <button class="btn btn-sm" id="trip-prev" ${this.tripFilter.offset <= 0 ? "disabled" : ""}>${this.t("prev")}</button>
              <button class="btn btn-sm" id="trip-next" ${pageEnd >= td.total ? "disabled" : ""}>${this.t("next")}</button>
            </div>
          </div>` : `<div class="empty">${ICONS.info}<span>${this.t("no_trips_filter")}</span></div>`}
      </div>
    `;
  }

  renderCharges() {
    const lang = this.resolveLang();
    const mapLbl = this.t("map_link");
    const cd = this.chargesData || { items: [], total: 0, filtered_totals: {}, available_months: [] };
    const ft = cd.filtered_totals || {};
    const months = cd.available_months || [];
    const items = cd.items || [];
    const pageStart = cd.total ? this.chargeFilter.offset + 1 : 0;
    const pageEnd = Math.min(this.chargeFilter.offset + items.length, cd.total);

    return `
      <div class="card">
        <div class="toolbar">
          <select id="charge-month">
            <option value="">${this.t("all_months")}</option>
            ${months.map((m) => `<option value="${esc(m)}" ${m === this.chargeFilter.month ? "selected" : ""}>${esc(m)}</option>`).join("")}
          </select>
          <input id="charge-q" type="text" placeholder="${this.t("search_ph")}" value="${esc(this.chargeFilter.q)}" style="min-width:220px;" />
          <button class="btn btn-primary" id="charge-apply">${this.t("filter_btn")}</button>
          <button class="btn" id="charge-export">${ICONS.download}<span>${this.t("export_csv")}</span></button>
        </div>

        <div class="summary-bar">
          <div><span>${this.t("charges_count")} </span><strong>${ft.count || 0}</strong></div>
          <div><span>${this.t("total_charged")} </span><strong class="blue">${fmtNum(ft.charged_kwh, 2)} kWh</strong></div>
          <div><span>${this.t("avg_per_charge")} </span><strong>${fmtNum(ft.avg_charged_kwh, 2)} kWh</strong></div>
          <div><span>${this.t("max_power")} </span><strong class="ok">${fmtNum(ft.max_power_kw, 1)} kW</strong></div>
          ${ft.total_cost ? `<div><span>${this.t("total_cost")}: </span><strong>${fmtNum(ft.total_cost, 2)} CZK</strong></div>` : ""}
        </div>

        ${items.length ? `
          <div class="table-wrap"><table>
            <thead>
              <tr>
                <th>${this.t("id_col")}</th>
                <th>${this.t("date_time")}</th>
                <th>${this.t("duration")}</th>
                <th>${this.t("place")}</th>
                <th>SoC</th>
                <th>${this.t("charged")}</th>
                <th>${this.t("total_cost")}</th>
                <th>${this.t("max_kw")}</th>
                <th>${this.t("avg_kw")}</th>
                <th>${this.t("max_temp")}</th>
                <th>${this.t("outside_temp")}</th>
                <th>Odo (km)</th>
                <th>${this.t("note_col")}</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              ${items.map((c) => {
                const targetCur = c.effective_target_currency || "CZK";
                const srcCur = c.effective_currency || targetCur;
                const costCell = c.converted_total_cost !== null && c.converted_total_cost !== undefined
                  ? `<div><strong>${fmtNum(c.converted_total_cost, 2)} ${esc(targetCur)}</strong></div>${srcCur !== targetCur && c.source_total_cost !== null ? `<div class="note">${fmtNum(c.source_total_cost, 2)} ${esc(srcCur)}</div>` : ""}`
                  : "--";
                const shortId = c.short_id || `C-${String(c.id || "").slice(0, 8)}`;
                const idTip = c.merged_ids && c.merged_ids.length > 1
                  ? `${c.id}\n(${this.t("merged_segments_fmt")}: ${c.merged_ids.length})\n${c.merged_ids.join(", ")}\n${this.t("copy_id_hint")}`
                  : `${c.id}\n${this.t("copy_id_hint")}`;
                return `
                <tr>
                  <td><button class="badge mono" data-copy-id="${esc(c.id)}" title="${esc(idTip)}" style="cursor:pointer;">${esc(shortId)}</button>${c.segment_count > 1 ? `<div class="note">(${c.segment_count}×)</div>` : ""}</td>
                  <td>${fmtTs(c.start_time_ms, lang)}</td>
                  <td>${c.duration_min !== null && c.duration_min !== undefined ? `${c.duration_min} min` : "--"}</td>
                  <td>
                    <div>${placeCell(c.resolved_place, c.lat, c.lon, mapLbl)}</div>
                    ${c.resolved_provider ? `<div class="note">${esc(c.resolved_provider)}</div>` : ""}
                  </td>
                  <td>${fmtNum(c.start_soc, 0)}→${fmtNum(c.end_soc, 0)} %</td>
                  <td class="blue"><strong>${fmtNum(c.charged_kwh, 2)} kWh</strong></td>
                  <td>${costCell}</td>
                  <td class="ok"><strong>${fmtNum(c.max_power_kw, 1)}</strong></td>
                  <td>${fmtNum(c.avg_power_kw, 1)}</td>
                  <td>${fmtNum(c.max_battery_temp, 0)}</td>
                  <td>${c.avg_outside_temp !== null && c.avg_outside_temp !== undefined ? `${fmtNum(c.avg_outside_temp, 0)} °C` : "—"}</td>
                  <td>${fmtInt(c.odometer_km, "--", lang)}</td>
                  <td>${c.note ? `<div class="note" style="max-width:140px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;cursor:help;" title="${esc(c.note)}">${esc(c.note)}</div>` : "—"}</td>
                  <td><button class="btn btn-icon" data-edit-charge="${esc(c.id)}" title="${this.t("edit_charge")}" aria-label="${this.t("edit_charge")}">${ICONS.edit}</button></td>
                </tr>`;
              }).join("")}
            </tbody>
          </table></div>
          <div class="pager">
            <div>${this.t("shown_of")} ${pageStart}–${pageEnd} ${this.t("of")} ${cd.total}</div>
            <div style="display:flex;gap:6px;">
              <button class="btn btn-sm" id="charge-prev" ${this.chargeFilter.offset <= 0 ? "disabled" : ""}>${this.t("prev")}</button>
              <button class="btn btn-sm" id="charge-next" ${pageEnd >= cd.total ? "disabled" : ""}>${this.t("next")}</button>
            </div>
          </div>` : `<div class="empty">${ICONS.info}<span>${this.t("no_charges_filter")}</span></div>`}
      </div>
    `;
  }

  renderCosts() {
    const lang = this.resolveLang();
    const cd = this.costsData || { currency: "CZK", totals: {}, averages: {}, by_category: [], monthly_costs: [], expenses: [] };
    const t = cd.totals || {};
    const a = cd.averages || {};
    const cur = cd.currency || "CZK";
    const expenses = cd.expenses || [];
    const byCat = cd.by_category || [];
    const monthly = cd.monthly_costs || [];
    const categories = ["service", "tires", "insurance", "inspection", "accessories", "other"];
    const currencies = ["CZK", "EUR", "PLN", "USD", "GBP", "CHF"];
    const catLabel = (cat) => this.t(`costs_cat_${cat}`) || cat;
    const todayStr = new Date().toISOString().slice(0, 10);

    return `
      <div class="kpi-grid">
        <div class="kpi-card">
          <div class="kpi-top">
            <span class="kpi-label">${this.t("costs_total_title")}</span>
            <span class="kpi-icon icon-accent">${ICONS.wallet}</span>
          </div>
          <div class="kpi-val">${fmtNum(t.total_cost, 2)}<span class="kpi-unit">${esc(cur)}</span></div>
          <div class="kpi-sub">${fmtNum(t.effective_distance_km, 1)} km • ${t.months_active || 0} ${this.t("costs_month_count_fmt")}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-top">
            <span class="kpi-label">${this.t("costs_charging_title")}</span>
            <span class="kpi-icon icon-ok">${ICONS.charges}</span>
          </div>
          <div class="kpi-val blue">${fmtNum(t.charging_cost, 2)}<span class="kpi-unit">${esc(cur)}</span></div>
          <div class="kpi-sub">${fmtNum(t.charged_kwh, 2)} kWh • ${a.avg_price_per_kwh !== null && a.avg_price_per_kwh !== undefined ? `${fmtNum(a.avg_price_per_kwh, 2)} ${esc(cur)}/kWh` : "--"}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-top">
            <span class="kpi-label">${this.t("costs_service_title")}</span>
            <span class="kpi-icon icon-warn">${ICONS.edit}</span>
          </div>
          <div class="kpi-val">${fmtNum(t.service_cost, 2)}<span class="kpi-unit">${esc(cur)}</span></div>
          <div class="kpi-sub">${t.expense_count || 0} ${this.t("costs_records_word")}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-top">
            <span class="kpi-label">${this.t("costs_per_km_title")}</span>
            <span class="kpi-icon icon-muted">${ICONS.gauge}</span>
          </div>
          <div class="kpi-val ok">${a.cost_per_km_total !== null && a.cost_per_km_total !== undefined ? fmtNum(a.cost_per_km_total, 2) : "--"}<span class="kpi-unit">${esc(cur)}/km</span></div>
          <div class="kpi-sub">${this.t("costs_km_charging")}: ${a.cost_per_km_charging !== null && a.cost_per_km_charging !== undefined ? `${fmtNum(a.cost_per_km_charging, 2)} ${esc(cur)}` : "--"}</div>
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <h2>${ICONS.gauge}<span>${this.t("costs_averages_title")}</span></h2>
          <span class="badge">${this.t("costs_effective_dist")}: ${fmtNum(t.effective_distance_km, 1)} km</span>
        </div>
        <div class="kpi-grid" style="margin-bottom:0;">
          <div class="vital">
            <span class="vital-label">${this.t("costs_km_charging")}</span>
            <div class="vital-value blue">${a.cost_per_km_charging !== null && a.cost_per_km_charging !== undefined ? fmtNum(a.cost_per_km_charging, 2) : "--"}<span class="vital-unit">${esc(cur)}/km</span></div>
            <div class="kpi-sub">${this.t("costs_100km_charging")}: ${a.cost_per_100km_charging !== null && a.cost_per_100km_charging !== undefined ? `${fmtNum(a.cost_per_100km_charging, 1)} ${esc(cur)}` : "--"}</div>
          </div>
          <div class="vital">
            <span class="vital-label">${this.t("costs_km_service")}</span>
            <div class="vital-value warn">${a.cost_per_km_service !== null && a.cost_per_km_service !== undefined ? fmtNum(a.cost_per_km_service, 2) : "--"}<span class="vital-unit">${esc(cur)}/km</span></div>
            <div class="kpi-sub">${t.expense_count || 0} ${this.t("costs_records_word")}</div>
          </div>
          <div class="vital">
            <span class="vital-label">${this.t("costs_km_total")}</span>
            <div class="vital-value ok">${a.cost_per_km_total !== null && a.cost_per_km_total !== undefined ? fmtNum(a.cost_per_km_total, 2) : "--"}<span class="vital-unit">${esc(cur)}/km</span></div>
            <div class="kpi-sub">${this.t("costs_100km_total")}: ${a.cost_per_100km_total !== null && a.cost_per_100km_total !== undefined ? `${fmtNum(a.cost_per_100km_total, 1)} ${esc(cur)}` : "--"}</div>
          </div>
          <div class="vital">
            <span class="vital-label">${this.t("costs_avg_month_total")}</span>
            <div class="vital-value">${a.avg_cost_per_month_total !== null && a.avg_cost_per_month_total !== undefined ? fmtNum(a.avg_cost_per_month_total, 0) : "--"}<span class="vital-unit">${esc(cur)}</span></div>
            <div class="kpi-sub">${this.t("costs_avg_month_chg")}: ${a.avg_cost_per_month_charging !== null && a.avg_cost_per_month_charging !== undefined ? `${fmtNum(a.avg_cost_per_month_charging, 0)} ${esc(cur)}` : "--"} • ${this.t("costs_avg_per_charge")}: ${a.avg_cost_per_charge !== null && a.avg_cost_per_charge !== undefined ? `${fmtNum(a.avg_cost_per_charge, 1)} ${esc(cur)}` : "--"}</div>
          </div>
        </div>
      </div>

      <div class="two-col">
        <div class="card">
          <div class="card-head">
            <h2>${ICONS.months}<span>${this.t("costs_monthly_chart")}</span></h2>
          </div>
          ${this.renderBarChart(monthly, "total_cost", "var(--z-accent)", cur)}
        </div>
        <div class="card">
          <div class="card-head">
            <h2>${ICONS.wallet}<span>${this.t("costs_by_category")}</span></h2>
          </div>
          ${byCat.length ? `
            <div style="display:flex;flex-direction:column;gap:10px;">
              ${byCat.map((item) => `
                <div>
                  <div style="display:flex;justify-content:space-between;font-size:13px;margin-bottom:4px;">
                    <span><strong>${esc(catLabel(item.category))}</strong> <span style="color:var(--z-text-muted);">(${item.count})</span></span>
                    <span><strong>${fmtNum(item.amount, 2)} ${esc(cur)}</strong> <span style="color:var(--z-text-muted);">(${fmtNum(item.share_pct, 1)} %)</span></span>
                  </div>
                  <div class="progress-track" style="height:6px;">
                    <div class="progress-fill sm ${item.category === "charging" ? "fill-accent" : "fill-warn"}" style="width:${Math.max(2, Math.min(100, Number(item.share_pct || 0))).toFixed(1)}%;"></div>
                  </div>
                </div>`).join("")}
            </div>` : `<div class="empty">${ICONS.info}<span>${this.t("costs_no_expenses")}</span></div>`}
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <h2>${ICONS.edit}<span>${this.t("costs_expenses_title")} (${expenses.length})</span></h2>
          <button class="btn btn-primary btn-sm" id="exp-open-add">${ICONS.plus}<span>${this.t("add_btn")}</span></button>
        </div>
        ${expenses.length ? `
          <div class="table-wrap"><table>
            <thead>
              <tr>
                <th>${this.t("id_col")}</th>
                <th>${this.t("date")}</th>
                <th>${this.t("type")}</th>
                <th>${this.t("name")}</th>
                <th>${this.t("costs_where_col")}</th>
                <th>${this.t("costs_amount_ph")}</th>
                <th>${this.t("odometer")}</th>
                <th>${this.t("note_col")}</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              ${expenses.map((e) => `
                <tr>
                  <td><button class="badge mono" data-copy-id="${esc(e.id)}" title="${esc(e.id)}" style="cursor:pointer;">${esc(e.short_id || `E-${String(e.id || "").slice(0, 8)}`)}</button></td>
                  <td>${fmtDateShort(e.date_ms, lang)}</td>
                  <td><span class="badge">${esc(catLabel(e.category))}</span></td>
                  <td><strong>${esc(e.title)}</strong></td>
                  <td>${e.location ? esc(e.location) : "—"}</td>
                  <td>
                    <div><strong>${fmtNum(e.converted_amount, 2)} ${esc(e.target_currency || cur)}</strong></div>
                    ${(e.currency && e.currency !== (e.target_currency || cur)) ? `<div class="note">${fmtNum(e.amount, 2)} ${esc(e.currency)}</div>` : ""}
                  </td>
                  <td>${e.odometer_km !== null && e.odometer_km !== undefined ? `${fmtInt(e.odometer_km, "--", lang)} km` : "—"}</td>
                  <td>${e.note ? `<div class="note" title="${esc(e.note)}">${esc(e.note)}</div>` : "—"}</td>
                  <td style="white-space:nowrap;">
                    <button class="btn btn-icon" data-edit-expense="${esc(e.id)}" title="${this.t("costs_edit_expense")}">${ICONS.edit}</button>
                    <button class="btn btn-icon btn-danger" data-del-expense="${esc(e.id)}" title="${this.t("delete_btn")}">${ICONS.trash}</button>
                  </td>
                </tr>`).join("")}
            </tbody>
          </table></div>` : `<div class="empty">${ICONS.info}<span>${this.t("costs_no_expenses")}</span></div>`}
      </div>
    `;
  }

  renderMonths() {
    const lang = this.resolveLang();
    const d = this.summary || {};
    const months = this.filterMonthsByRange(d.monthly_stats || []);
    const odoPts = this.filterByRange((d.odometer_history || []).filter((p) => p && p.odometer_km !== null && p.odometer_km !== undefined));
    const chgPts = this.filterByRange((d.charge_history || []).filter((p) => p && p.charged_kwh !== null && p.charged_kwh !== undefined));
    const sohPts = this.filterByRange((d.soh_history || []).filter((p) => p && p.soh !== null && p.soh !== undefined));
    const latestOdo = odoPts.length ? odoPts[odoPts.length - 1].odometer_km : null;
    const totalChg = chgPts.reduce((acc, p) => acc + Number(p.charged_kwh || 0), 0);
    const dayWord = (n) => (lang === "cs" ? (n === 1 ? this.t("day_1") : n < 5 ? this.t("day_2") : this.t("day_n")) : (n === 1 ? this.t("day_1") : this.t("day_n")));
    const snapWord = (n) => (lang === "cs" ? (n === 1 ? this.t("snap_1") : n < 5 ? this.t("snap_2") : this.t("snap_n")) : (n === 1 ? this.t("snap_1") : this.t("snap_n")));
    const latestSoh = sohPts.length ? sohPts[sohPts.length - 1].soh : null;

    return `
      <div class="range-bar">
        <span class="range-label">${this.t("chart_range")}</span>
        <div class="range-pills" role="group" aria-label="${this.t("chart_range")}">
          ${CHART_RANGES.map((r) => `<button class="range-btn ${this.chartRange === r.id ? "active" : ""}" data-range="${r.id}">${this.t(`range_${r.id}`)}</button>`).join("")}
        </div>
      </div>

      <div class="two-col">
        <div class="card">
          <div class="card-head">
            <h2>${ICONS.gauge}<span>${this.t("monthly_cons")}</span></h2>
          </div>
          ${this.renderBarChart(months, "avg_consumption_kwh100", "var(--z-accent)", "kWh/100km")}
        </div>
        <div class="card">
          <div class="card-head">
            <h2>${ICONS.charges}<span>${this.t("monthly_chg")}</span></h2>
          </div>
          ${this.renderBarChart(months, "charged_kwh", "var(--z-ok)", "kWh")}
        </div>
      </div>

      <div class="two-col">
        <div class="card">
          <div class="card-head">
            <h2>${ICONS.trips}<span>${this.t("odo_chart")}</span></h2>
            ${odoPts.length ? `<span class="badge">${fmtInt(latestOdo, "--", lang)} km • ${odoPts.length} ${dayWord(odoPts.length)}</span>` : ""}
          </div>
          ${this.renderOdometerSvg(odoPts)}
        </div>
        <div class="card">
          <div class="card-head">
            <h2>${ICONS.charges}<span>${this.t("chg_chart")}</span></h2>
            ${chgPts.length ? `<span class="badge">${chgPts.length} ${this.t("charges_word")} • ${fmtNum(totalChg, 2)} kWh</span>` : ""}
          </div>
          ${this.renderChargeHistorySvg(chgPts)}
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <h2>${ICONS.heart}<span>${this.t("soh_curve")}</span></h2>
          ${sohPts.length ? `<span class="badge">${this.t("current")}: ${fmtNum(latestSoh, 0)} % • ${sohPts.length} ${snapWord(sohPts.length)}</span>` : ""}
        </div>
        ${this.renderSohSvg(sohPts)}
      </div>

      <div class="card">
        <div class="card-head">
          <h2>${ICONS.months}<span>${this.t("monthly_table")}</span></h2>
        </div>
        ${months.length ? `
          <div class="table-wrap"><table>
            <thead><tr><th>${this.t("month")}</th><th>${this.t("tab_trips")}</th><th>${this.t("driven_km")}</th><th>${this.t("energy_kwh")}</th><th>${this.t("consumption")}</th><th>${this.t("tab_charges")}</th><th>${this.t("charged_kwh")}</th></tr></thead>
            <tbody>
              ${months.map((m) => `
                <tr class="clickable" data-month-jump="${esc(m.month)}">
                  <td class="mono"><strong>${esc(m.month)}</strong></td>
                  <td>${m.trip_count}</td>
                  <td>${fmtNum(m.distance_km, 1)}</td>
                  <td>${fmtNum(m.energy_used_kwh, 2)}</td>
                  <td class="blue"><strong>${fmtNum(m.avg_consumption_kwh100, 1)}</strong></td>
                  <td>${m.charge_count}</td>
                  <td class="ok"><strong>${fmtNum(m.charged_kwh, 2)}</strong></td>
                </tr>`).join("")}
            </tbody>
          </table></div>` : `<div class="empty">${ICONS.info}<span>${this.t("no_monthly_table")}</span></div>`}
      </div>
    `;
  }

  renderBattery() {
    const d = this.summary || {};
    const lsn = d.latest_snapshot || {};
    const cells = lsn.cell_voltages || [];
    const avg = cells.length ? cells.reduce((a, b) => a + b, 0) / cells.length : 0;
    const dtcs = lsn.active_dtcs || [];

    return `
      <div class="card">
        <div class="card-head">
          <h2>${ICONS.battery}<span>${this.t("heatmap_title")}</span></h2>
          ${cells.length ? `<span class="badge">${this.t("average")}: ${fmtNum(avg, 3)} V • Δ ${fmtNum(lsn.cell_imbalance_mv, 0)} mV</span>` : ""}
        </div>
        ${cells.length ? `
          <div class="cells">
            ${cells.map((v, i) => {
              const dm = Math.abs((v - avg) * 1000);
              const cls = dm >= 25 ? "cell-crit" : dm >= 12 ? "cell-warn" : "cell-ok";
              return `<div class="cell ${cls}" title="${this.t("cell")} ${i + 1}: ${fmtNum(v, 3)} V (Δ ${fmtNum(dm, 0)} mV)"><div class="cell-idx">${i + 1}</div><div>${fmtNum(v, 2)}</div></div>`;
            }).join("")}
          </div>` : `<div class="empty">${ICONS.info}<span>${this.t("heatmap_empty")}</span></div>`}
      </div>

      <div class="card">
        <div class="card-head">
          <h2>${dtcs.length ? ICONS.alert : ICONS.check}<span>${this.t("active_dtcs")} (${dtcs.length})</span></h2>
        </div>
        ${dtcs.length ? `
          <div class="table-wrap"><table>
            <thead><tr><th>ECU</th><th>Code</th><th>${this.t("severity")}</th><th>${this.t("description")}</th></tr></thead>
            <tbody>${dtcs.map((x) => `
              <tr>
                <td><strong>${esc(x.ecu)}</strong></td>
                <td class="mono">${esc(x.code)}</td>
                <td><span class="pill ${String(x.severity || "").toLowerCase().includes("crit") ? "pill-crit" : "pill-warn"}">${esc(x.severity)}</span></td>
                <td>${esc(x.titleCs)}</td>
              </tr>`).join("")}
            </tbody>
          </table></div>` : `<div class="status-banner status-banner-ok">${ICONS.check}<span>${this.t("no_dtcs")}</span></div>`}
      </div>
    `;
  }

  renderDtc() {
    const lang = this.resolveLang();
    const d = this.dtcData || { items: [], ecus: [], stats: {} };
    const stats = d.stats || {};
    const items = d.items || [];
    const ecus = d.ecus || [];

    const badgeCls = (evType) => {
      if (evType === "CLEARED") return "pill-ok";
      if (evType === "REAPPEARED" || evType === "PERSISTED_AFTER_CLEAR") return "pill-crit";
      if (evType === "RESOLVED_BY_CAR") return "pill-accent";
      return "pill-warn";
    };

    const rowsHtml = items.length === 0
      ? `<div class="empty">${ICONS.info}<span>${esc(this.t("dtc_empty"))}</span></div>`
      : `<div class="table-wrap"><table>
          <thead><tr>
            <th>${esc(this.t("dtc_col_time"))}</th>
            <th>${esc(this.t("dtc_col_ecu"))}</th>
            <th>${esc(this.t("dtc_col_event"))}</th>
            <th>${esc(this.t("dtc_col_title"))}</th>
            <th>${esc(this.t("dtc_col_odo"))}</th>
            <th>${esc(this.t("dtc_col_note"))}</th>
            <th></th>
          </tr></thead>
          <tbody>
            ${items.map((r) => {
              const evLabel = this.t(`dtc_ev_${r.event_type}`) || r.event_type;
              const odoParts = [];
              if (r.odometer_km !== null && r.odometer_km !== undefined) odoParts.push(`${fmtInt(r.odometer_km, "--", lang)} km`);
              if (r.car_mileage_km !== null && r.car_mileage_km !== undefined) odoParts.push(`ECU: ${fmtInt(r.car_mileage_km, "--", lang)} km`);
              if (r.car_occurrence_count !== null && r.car_occurrence_count !== undefined) odoParts.push(`${r.car_occurrence_count}×`);
              return `<tr>
                <td class="mono">${esc(fmtTs(r.timestamp_ms, lang))}</td>
                <td><span class="mono"><strong>${esc(r.ecu)}</strong> • ${esc(r.code)}</span></td>
                <td><span class="pill ${badgeCls(r.event_type)}">${esc(evLabel)}</span>${r.is_recurring ? ` <span class="pill pill-crit">${esc(String(r.times_detected || 1))}×</span>` : ""}</td>
                <td>${esc(r.title_cs || r.raw_id)}</td>
                <td class="mono">${esc(odoParts.join(" • ") || "--")}</td>
                <td>${esc(r.note || "")}</td>
                <td style="white-space:nowrap;">
                  <button class="btn btn-sm" data-dtc-edit="${esc(r.id)}" title="${esc(this.t("dtc_edit_note"))}">${ICONS.edit}</button>
                  <button class="btn btn-sm" data-dtc-del="${esc(r.id)}" title="Delete">✕</button>
                </td>
              </tr>`;
            }).join("")}
          </tbody>
        </table></div>`;

    return `
      <div class="kpi-grid">
        <div class="kpi"><div class="kpi-label">${esc(this.t("dtc_active"))}</div><div class="kpi-val">${esc(String(stats.active || 0))}</div></div>
        <div class="kpi"><div class="kpi-label">${esc(this.t("dtc_recurring"))}</div><div class="kpi-val" style="color:var(--z-crit);">${esc(String(stats.recurring || 0))}</div></div>
        <div class="kpi"><div class="kpi-label">${esc(this.t("dtc_cleared"))}</div><div class="kpi-val" style="color:var(--z-ok);">${esc(String(stats.cleared || 0))}</div></div>
        <div class="kpi"><div class="kpi-label">${esc(this.t("dtc_total_events"))}</div><div class="kpi-val">${esc(String(stats.total || 0))}</div></div>
      </div>

      <div class="card">
        <div class="toolbar">
          <select id="dtc-ecu">
            <option value="ALL">${esc(this.t("dtc_all_ecus"))}</option>
            ${ecus.map((e) => `<option value="${esc(e)}" ${this.dtcFilter.ecu === e ? "selected" : ""}>${esc(e)}</option>`).join("")}
          </select>
          <select id="dtc-type">
            <option value="ALL">${esc(this.t("dtc_all_events"))}</option>
            ${["DETECTED", "REAPPEARED", "PERSISTED_AFTER_CLEAR", "CLEARED", "RESOLVED_BY_CAR"].map((et) =>
              `<option value="${et}" ${this.dtcFilter.event_type === et ? "selected" : ""}>${esc(this.t(`dtc_ev_${et}`))}</option>`
            ).join("")}
          </select>
          <input type="text" id="dtc-q" placeholder="${esc(this.t("dtc_search_ph"))}" value="${esc(this.dtcFilter.q || "")}" />
          <button class="btn btn-sm" id="dtc-apply">${esc(this.t("refresh"))}</button>
          <button class="btn btn-sm" id="dtc-export">CSV</button>
        </div>
        ${rowsHtml}
      </div>
    `;
  }

  renderSettings() {
    const mapLbl = this.t("map_link");
    const d = this.summary || {};
    const places = d.places || [];
    const placeKindLabel = (k) => this.t(`place_${k}`) || k;
    const currencies = ["CZK", "EUR", "PLN", "USD", "GBP", "CHF"];

    return `
      <div class="card">
        <div class="card-head">
          <h2>${ICONS.pin}<span>${this.t("saved_places")} (${places.length})</span></h2>
        </div>
        <div class="chart-caption" style="margin-top:0;margin-bottom:12px;">${this.t("places_desc")}</div>
        <div class="form-row" style="margin-bottom:14px;flex-wrap:wrap;gap:8px;">
          <div><input id="pl-name" placeholder="${this.t("place_name_ph")}" /></div>
          <div><input id="pl-lat" type="number" step="any" placeholder="Lat" style="width:110px;" /></div>
          <div><input id="pl-lon" type="number" step="any" placeholder="Lon" style="width:110px;" /></div>
          <div><input id="pl-radius" type="number" value="150" placeholder="${this.t("radius_ph")}" style="width:90px;" /></div>
          <div>
            <select id="pl-kind">
              <option value="home">${this.t("place_home")}</option>
              <option value="charger">${this.t("place_charger")}</option>
              <option value="work">${this.t("place_work")}</option>
              <option value="general">${this.t("place_general")}</option>
            </select>
          </div>
          <div><input id="pl-provider" placeholder="${this.t("provider_ph")}" /></div>
          <div><input id="pl-price" type="number" step="any" placeholder="${this.t("price_per_kwh")}" style="width:105px;" /></div>
          <div>
            <select id="pl-currency">
              ${currencies.map((cur) => `<option value="${cur}">${cur}</option>`).join("")}
            </select>
          </div>
          <div><button class="btn btn-primary" id="pl-add">${this.t("add_btn")}</button></div>
        </div>
        ${places.length ? `
          <div class="table-wrap"><table>
            <thead><tr><th>${this.t("name")}</th><th>${this.t("type")}</th><th>${this.t("provider")}</th><th>${this.t("price_per_kwh")}</th><th>GPS</th><th>${this.t("radius")}</th><th></th></tr></thead>
            <tbody>
              ${places.map((p) => `
                <tr>
                  <td><strong>${esc(p.name)}</strong></td>
                  <td><span class="badge">${esc(placeKindLabel(p.kind))}</span></td>
                  <td>${p.provider ? esc(p.provider) : "—"}</td>
                  <td>${p.price_per_kwh !== null && p.price_per_kwh !== undefined ? `${fmtNum(p.price_per_kwh, 2)} ${esc(p.currency || "CZK")}` : "—"}</td>
                  <td>${placeCell("", p.lat, p.lon, mapLbl)}</td>
                  <td>${fmtNum(p.radius_m, 0)} m</td>
                  <td style="white-space:nowrap;">
                    <button class="btn btn-icon" data-edit-place="${esc(p.id)}" title="${this.t("edit_place")}" aria-label="${this.t("edit_place")}">${ICONS.edit}</button>
                    <button class="btn btn-sm btn-danger" data-del-place="${esc(p.id)}">${this.t("delete_btn")}</button>
                  </td>
                </tr>`).join("")}
            </tbody>
          </table></div>` : `<div class="empty">${ICONS.info}<span>${this.t("no_places")}</span></div>`}
      </div>
    `;
  }

  renderModal() {
    if (!this.modal) return "";
    const lang = this.resolveLang();
    if (this.modal.type === "trip") {
      const t = this.modal.item;
      return `
        <div class="modal-bg" id="modal-bg">
          <div class="modal">
            <h2 style="margin-bottom:4px;">${this.t("modal_edit_trip")} — ${t.time_estimated ? "~ " : ""}${fmtTs(t.start_time_ms, lang)}</h2>
            <div class="mono" style="font-size:11px;color:var(--z-text-muted);margin-bottom:8px;word-break:break-all;">ID: ${esc(t.id)}${t.segment_count > 1 ? ` (${t.segment_count}× ${this.t("merged_segments_fmt")})` : ""}</div>
            ${t.is_inferred ? `<div class="status-banner" style="background:var(--z-warn-soft);color:var(--z-warn);border:1px solid rgba(217,119,6,0.28);margin-bottom:10px;font-size:12px;">${ICONS.info}<span>${esc(this.t("inferred_modal_hint"))}</span></div>` : ""}
            <label>${this.t("modal_from")}</label>
            <input id="m-start-place" value="${esc(t.start_place || t.resolved_start_place || "")}" placeholder="${this.t("modal_from_ph")}" />
            <label>${this.t("modal_to")}</label>
            <input id="m-end-place" value="${esc(t.end_place || t.resolved_end_place || "")}" placeholder="${this.t("modal_to_ph")}" />
            <label>${this.t("modal_note")}</label>
            <input id="m-note" value="${esc(t.note || "")}" placeholder="${this.t("modal_note_ph")}" />
            <div style="margin-top:12px;display:flex;gap:6px;flex-wrap:wrap;">
              ${t.start_lat !== null && t.start_lat !== undefined ? `<button class="btn btn-sm" id="m-save-start-gps">${this.t("save_start_gps")}</button>` : ""}
              ${t.end_lat !== null && t.end_lat !== undefined ? `<button class="btn btn-sm" id="m-save-end-gps">${this.t("save_end_gps")}</button>` : ""}
            </div>
            <div class="modal-actions" style="justify-content:space-between;">
              <button class="btn btn-danger" id="m-delete-trip">${ICONS.trash}<span>${this.t("delete_btn")}</span></button>
              <div style="display:flex;gap:8px;">
                <button class="btn" id="m-cancel">${this.t("cancel")}</button>
                <button class="btn btn-primary" id="m-save">${this.t("save")}</button>
              </div>
            </div>
          </div>
        </div>`;
    }
    if (this.modal.type === "charge") {
      const c = this.modal.item;
      const currencies = ["CZK", "EUR", "PLN", "USD", "GBP", "CHF"];
      const srcCur = c.effective_currency || c.currency || "CZK";
      const tgtCur = c.effective_target_currency || c.target_currency || "CZK";
      const priceVal = c.effective_price_per_kwh ?? c.price_per_kwh ?? "";
      const exRateVal = c.effective_exchange_rate ?? c.exchange_rate ?? 1;
      const feeVal = c.effective_extra_fee ?? c.extra_fee ?? 0;
      const kwh = Number(c.charged_kwh || 0);
      const chargePlaces = (this.chargesData && this.chargesData.charge_places) || [];
      const currentPlace = (c.place || c.resolved_place || "").trim();
      const matchedPlace = chargePlaces.find((p) => p.name.toLowerCase() === currentPlace.toLowerCase());
      const selectVal = matchedPlace ? matchedPlace.name : (currentPlace ? "__new__" : "");
      return `
        <div class="modal-bg" id="modal-bg">
          <div class="modal">
            <h2 style="margin-bottom:4px;">${this.t("modal_edit_charge")} — ${fmtTs(c.start_time_ms, lang)}</h2>
            <div class="mono" style="font-size:11px;color:var(--z-text-muted);margin-bottom:6px;word-break:break-all;">ID: ${esc(c.id)}${c.segment_count > 1 ? ` (${c.segment_count}× ${this.t("merged_segments_fmt")})` : ""}</div>
            <div style="font-size:12px;color:var(--z-text-muted);margin-bottom:10px;">${fmtNum(kwh, 2)} kWh</div>
            <label>${this.t("modal_charge_place")}</label>
            ${chargePlaces.length ? `<select id="m-place-select" style="margin-bottom:6px;">
              <option value="" ${selectVal === "" ? "selected" : ""}>${esc(this.t("charge_place_select_ph"))}</option>
              ${chargePlaces.map((p) => `<option value="${esc(p.name)}" ${selectVal === p.name ? "selected" : ""}>${esc(p.name)}${p.count > 0 ? ` (${p.count}×)` : ""}</option>`).join("")}
              <option value="__new__" ${selectVal === "__new__" ? "selected" : ""}>${esc(this.t("charge_place_new_opt"))}</option>
            </select>` : ""}
            <input id="m-place" value="${esc(currentPlace)}" placeholder="${this.t("modal_charge_ph")}" />
            <label>${this.t("provider")}</label>
            <input id="m-provider" value="${esc(c.provider || c.resolved_provider || "")}" placeholder="${this.t("provider_ph")}" />
            <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
              <div>
                <label>${this.t("price_per_kwh")}</label>
                <input id="m-price" type="number" step="any" value="${esc(priceVal)}" placeholder="0.00" />
              </div>
              <div>
                <label>${this.t("currency")}</label>
                <select id="m-currency">
                  ${currencies.map((cur) => `<option value="${cur}" ${cur === srcCur ? "selected" : ""}>${cur}</option>`).join("")}
                </select>
              </div>
            </div>
            <label>${this.t("extra_fee")} (${esc(srcCur)})</label>
            <input id="m-extra-fee" type="number" step="any" value="${esc(feeVal)}" placeholder="${this.t("extra_fee_ph")}" />
            <div style="margin-top:10px;padding-top:10px;border-top:1px solid var(--z-border);">
              <div style="font-size:12px;font-weight:600;margin-bottom:6px;">${this.t("fx_section")}</div>
              <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
                <div>
                  <label>${this.t("exchange_rate")}</label>
                  <input id="m-ex-rate" type="number" step="any" value="${esc(exRateVal)}" placeholder="1.0" />
                </div>
                <div>
                  <label>${this.t("target_currency")}</label>
                  <select id="m-target-currency">
                    ${currencies.map((cur) => `<option value="${cur}" ${cur === tgtCur ? "selected" : ""}>${cur}</option>`).join("")}
                  </select>
                </div>
              </div>
              <div id="m-cost-preview" style="margin-top:8px;font-size:13px;font-weight:600;color:var(--z-accent);"></div>
            </div>
            <label>${this.t("modal_note")}</label>
            <input id="m-note" value="${esc(c.note || "")}" placeholder="${this.t("modal_charge_note_ph")}" />
            <div style="margin-top:12px;">
              ${c.lat !== null && c.lat !== undefined ? `<button class="btn btn-sm" id="m-save-charge-gps">${this.t("save_charge_gps")}</button>` : ""}
            </div>
            <div class="modal-actions" style="justify-content:space-between;">
              <button class="btn btn-danger" id="m-delete-charge">${ICONS.trash}<span>${this.t("delete_btn")}</span></button>
              <div style="display:flex;gap:8px;">
                <button class="btn" id="m-cancel">${this.t("cancel")}</button>
                <button class="btn btn-primary" id="m-save">${this.t("save")}</button>
              </div>
            </div>
          </div>
        </div>`;
    }
    if (this.modal.type === "expense") {
      const isCreate = this.modal.mode === "create";
      const e = this.modal.item || {};
      const categories = ["service", "tires", "insurance", "inspection", "accessories", "other"];
      const currencies = ["CZK", "EUR", "PLN", "USD", "GBP", "CHF"];
      const catLabel = (cat) => this.t(`costs_cat_${cat}`) || cat;
      const dateStr = e.date_ms ? new Date(e.date_ms).toISOString().slice(0, 10) : new Date().toISOString().slice(0, 10);
      return `
        <div class="modal-bg" id="modal-bg">
          <div class="modal modal-lg">
            <h2 style="margin-bottom:${isCreate ? "10px" : "4px"};">${isCreate ? this.t("costs_modal_add_title") : this.t("costs_edit_expense")}</h2>
            ${isCreate ? "" : `<div class="mono" style="font-size:11px;color:var(--z-text-muted);margin-bottom:8px;word-break:break-all;">ID: ${esc(e.id)}</div>`}
            <label>${this.t("costs_what")} *</label>
            <input id="me-title" value="${esc(e.title || "")}" placeholder="${this.t("costs_title_ph")}" />
            <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;">
              <div>
                <label>${this.t("type")}</label>
                <select id="me-cat">
                  ${categories.map((cat) => `<option value="${cat}" ${(e.category || "service") === cat ? "selected" : ""}>${esc(catLabel(cat))}</option>`).join("")}
                </select>
              </div>
              <div>
                <label>${this.t("costs_where")}</label>
                <input id="me-location" value="${esc(e.location || "")}" placeholder="${this.t("costs_where_ph")}" />
              </div>
            </div>
            <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;">
              <div><label>${this.t("date")}</label><input id="me-date" type="date" value="${dateStr}" /></div>
              <div><label>${this.t("odometer")} (km)</label><input id="me-odo" type="number" step="1" value="${esc(e.odometer_km ?? "")}" placeholder="${this.t("costs_odo_ph")}" /></div>
            </div>
            <div style="display:grid;grid-template-columns:1.4fr 1fr 0.9fr;gap:10px;">
              <div><label>${this.t("costs_how_much")} *</label><input id="me-amount" type="number" step="any" value="${esc(e.amount ?? "")}" placeholder="0" /></div>
              <div>
                <label>${this.t("currency")}</label>
                <select id="me-currency">
                  ${currencies.map((cur) => `<option value="${cur}" ${(e.currency || "CZK") === cur ? "selected" : ""}>${cur}</option>`).join("")}
                </select>
              </div>
              <div><label>${this.t("exchange_rate")}</label><input id="me-rate" type="number" step="any" value="${esc(e.exchange_rate ?? 1)}" /></div>
            </div>
            <div id="me-cost-preview" style="margin-top:8px;font-size:13px;font-weight:600;color:var(--z-accent);"></div>
            <label>${this.t("modal_note")}</label>
            <textarea id="me-note" rows="2" placeholder="${this.t("costs_note_ph")}">${esc(e.note || "")}</textarea>
            <div class="modal-err" id="me-error"></div>
            <div class="modal-actions"${isCreate ? "" : ` style="justify-content:space-between;"`}>
              ${isCreate ? "" : `<button class="btn btn-danger" id="me-delete">${ICONS.trash}<span>${this.t("delete_btn")}</span></button>`}
              <div style="display:flex;gap:8px;">
                <button class="btn" id="m-cancel">${this.t("cancel")}</button>
                <button class="btn btn-primary" id="me-save">${this.t("save")}</button>
              </div>
            </div>
          </div>
        </div>`;
    }
    if (this.modal.type === "dtc_note") {
      const r = this.modal.item;
      return `
        <div class="modal-backdrop" id="modal-backdrop">
          <div class="modal" role="dialog" aria-modal="true">
            <div class="modal-head">
              <h3>${esc(this.t("dtc_edit_note"))} • ${esc(r.ecu)} ${esc(r.code)}</h3>
              <button class="btn btn-icon" id="modal-close" aria-label="Close">✕</button>
            </div>
            <div class="modal-body">
              <div class="field">
                <label>${esc(this.t("dtc_col_note"))}</label>
                <textarea id="mdtc-note" rows="3">${esc(r.note || "")}</textarea>
              </div>
            </div>
            <div class="modal-foot">
              <button class="btn" id="modal-cancel">${esc(this.t("cancel"))}</button>
              <button class="btn btn-primary" id="mdtc-save">${esc(this.t("save"))}</button>
            </div>
          </div>
        </div>`;
    }
    if (this.modal.type === "place") {
      const p = this.modal.item;
      const currencies = ["CZK", "EUR", "PLN", "USD", "GBP", "CHF"];
      const pCur = (p.currency || "CZK").toUpperCase();
      return `
        <div class="modal-bg" id="modal-bg">
          <div class="modal">
            <h2 style="margin-bottom:4px;">${this.t("edit_place")} — ${esc(p.name)}</h2>
            <label>${this.t("name")}</label>
            <input id="mp-name" value="${esc(p.name)}" />
            <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
              <div><label>Lat</label><input id="mp-lat" type="number" step="any" value="${esc(p.lat)}" /></div>
              <div><label>Lon</label><input id="mp-lon" type="number" step="any" value="${esc(p.lon)}" /></div>
            </div>
            <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
              <div><label>${this.t("radius")} (m)</label><input id="mp-radius" type="number" value="${esc(p.radius_m || 150)}" /></div>
              <div>
                <label>${this.t("type")}</label>
                <select id="mp-kind">
                  <option value="home" ${p.kind === "home" ? "selected" : ""}>${this.t("place_home")}</option>
                  <option value="charger" ${p.kind === "charger" ? "selected" : ""}>${this.t("place_charger")}</option>
                  <option value="work" ${p.kind === "work" ? "selected" : ""}>${this.t("place_work")}</option>
                  <option value="general" ${p.kind === "general" ? "selected" : ""}>${this.t("place_general")}</option>
                </select>
              </div>
            </div>
            <label>${this.t("provider")}</label>
            <input id="mp-provider" value="${esc(p.provider || "")}" placeholder="${this.t("provider_ph")}" />
            <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
              <div><label>${this.t("price_per_kwh")}</label><input id="mp-price" type="number" step="any" value="${esc(p.price_per_kwh ?? "")}" placeholder="0.00" /></div>
              <div>
                <label>${this.t("currency")}</label>
                <select id="mp-currency">
                  ${currencies.map((cur) => `<option value="${cur}" ${cur === pCur ? "selected" : ""}>${cur}</option>`).join("")}
                </select>
              </div>
            </div>
            <div class="modal-actions">
              <button class="btn" id="m-cancel">${this.t("cancel")}</button>
              <button class="btn btn-primary" id="mp-save">${this.t("save")}</button>
            </div>
          </div>
        </div>`;
    }
    return "";
  }

  render() {
    const lang = this.resolveLang();
    const d = this.summary || {};
    const ls = d.latest_sample || {};
    const lsn = d.latest_snapshot || {};
    const odo = ls.odometer_km ?? lsn.odometer_km;
    const isHa = this.hasAttribute("embedded-ha");
    const isDark = this.getAttribute("data-theme") === "dark";
    const status = this.resolveStatusPill();

    const tabs = [
      ["overview", this.t("tab_overview"), ICONS.overview],
      ["trips", this.t("tab_trips"), ICONS.trips],
      ["charges", this.t("tab_charges"), ICONS.charges],
      ["costs", this.t("tab_costs"), ICONS.wallet],
      ["months", this.t("tab_charts"), ICONS.months],
      ["battery", this.t("tab_battery"), ICONS.battery],
      ["dtc", this.t("tab_dtc"), ICONS.info],
      ["settings", this.t("tab_settings"), ICONS.pin],
    ];

    let body = "";
    if (this.tab === "overview") body = this.renderOverview();
    else if (this.tab === "trips") body = this.renderTrips();
    else if (this.tab === "charges") body = this.renderCharges();
    else if (this.tab === "costs") body = this.renderCosts();
    else if (this.tab === "months") body = this.renderMonths();
    else if (this.tab === "battery") body = this.renderBattery();
    else if (this.tab === "dtc") body = this.renderDtc();
    else if (this.tab === "settings") body = this.renderSettings();

    this.shadowRoot.innerHTML = `
      <style>${STYLES}</style>
      <div class="wrap">
        <header class="${isHa ? "" : "standalone"}">
          <div class="head-left">
            ${isHa ? "" : `<h1>Renault ZOE Ph1 Q210</h1>`}
            <div class="meta-line">
              <span class="mono">VIN ${esc(d.vin || "VF1AG000000000000")}</span>
              ${odo !== null && odo !== undefined ? `<span class="dot-sep">•</span><span>${fmtInt(odo, "--", lang)} km</span>` : ""}
              <span class="dot-sep">•</span>
              <span>${this.t("last_data")} ${fmtTs(ls.timestamp_ms, lang)}</span>
            </div>
          </div>
          <div class="head-right">
            <span class="pill ${status.cls}"><span class="pill-dot"></span>${esc(status.text)}</span>
            <div class="lang-switch" role="group" aria-label="${this.t("toggle_lang")}">
              <button class="lang-btn ${lang === "en" ? "active" : ""}" data-lang="en">EN</button>
              <button class="lang-btn ${lang === "cs" ? "active" : ""}" data-lang="cs">CS</button>
            </div>
            ${isHa ? "" : `<button class="btn btn-icon" id="btn-theme" title="${isDark ? this.t("light_mode") : this.t("dark_mode")}" aria-label="${this.t("toggle_theme")}">${isDark ? ICONS.sun : ICONS.moon}</button>`}
            <button class="btn btn-sm" id="btn-refresh">${ICONS.refresh}<span>${this.t("refresh")}</span></button>
          </div>
        </header>

        <div class="tabs-wrap">
          <div class="tabs" role="tablist">
            ${tabs.map(([id, label, icon]) => `<button class="tab ${this.tab === id ? "active" : ""}" role="tab" aria-selected="${this.tab === id}" data-tab="${id}">${icon}<span>${label}</span></button>`).join("")}
          </div>
        </div>

        ${this.error ? `<div class="error">${esc(this.error)}</div>` : ""}
        ${this.loading && !this.summary ? `<div class="empty">${ICONS.info}<span>${this.t("loading")}</span></div>` : body}
      </div>
      ${this.renderModal()}
    `;

    this.bindEvents();
  }

  bindEvents() {
    const root = this.shadowRoot;
    root.getElementById("btn-refresh")?.addEventListener("click", () => this.refreshAll());
    root.getElementById("btn-theme")?.addEventListener("click", () => this.toggleTheme());
    root.querySelectorAll("[data-lang]").forEach((el) => {
      el.addEventListener("click", () => this.setLang(el.dataset.lang));
    });
    root.querySelectorAll("[data-range]").forEach((el) => {
      el.addEventListener("click", () => this.setChartRange(el.dataset.range));
    });

    root.querySelectorAll("[data-tab]").forEach((el) => {
      el.addEventListener("click", () => this.switchTab(el.dataset.tab));
    });
    root.querySelectorAll("[data-goto]").forEach((el) => {
      el.addEventListener("click", () => this.switchTab(el.dataset.goto));
    });
    root.querySelectorAll("[data-month-jump]").forEach((el) => {
      el.addEventListener("click", () => {
        this.tripFilter.month = el.dataset.monthJump;
        this.tripFilter.offset = 0;
        this.switchTab("trips");
      });
    });

    // Trips toolbar
    root.getElementById("trip-apply")?.addEventListener("click", () => {
      this.tripFilter.month = root.getElementById("trip-month").value;
      this.tripFilter.q = root.getElementById("trip-q").value.trim();
      this.tripFilter.offset = 0;
      this.loadTrips();
    });
    root.getElementById("trip-month")?.addEventListener("change", (e) => {
      this.tripFilter.month = e.target.value;
      this.tripFilter.offset = 0;
      this.loadTrips();
    });
    root.getElementById("trip-export")?.addEventListener("click", () => this.downloadCsv("trips"));
    const applyDtcFilters = () => {
      this.dtcFilter.ecu = root.getElementById("dtc-ecu")?.value || "ALL";
      this.dtcFilter.event_type = root.getElementById("dtc-type")?.value || "ALL";
      this.dtcFilter.q = root.getElementById("dtc-q")?.value.trim() || "";
      this.loadDtc();
    };
    root.getElementById("dtc-apply")?.addEventListener("click", applyDtcFilters);
    root.getElementById("dtc-ecu")?.addEventListener("change", (e) => {
      this.dtcFilter.ecu = e.target.value;
      this.loadDtc();
    });
    root.getElementById("dtc-type")?.addEventListener("change", (e) => {
      this.dtcFilter.event_type = e.target.value;
      this.loadDtc();
    });
    root.getElementById("dtc-q")?.addEventListener("keydown", (e) => {
      if (e.key === "Enter") applyDtcFilters();
    });
    root.getElementById("dtc-export")?.addEventListener("click", () => this.downloadCsv("dtc-events"));
    root.querySelectorAll("[data-dtc-edit]").forEach((el) => {
      el.addEventListener("click", () => {
        const id = el.dataset.dtcEdit;
        const item = (this.dtcData?.items || []).find((x) => x.id === id);
        if (item) {
          this.modal = { type: "dtc_note", item };
          this.render();
        }
      });
    });
    root.querySelectorAll("[data-dtc-del]").forEach((el) => {
      el.addEventListener("click", async () => {
        if (!window.confirm(this.t("dtc_confirm_delete"))) return;
        try {
          await this.api("DELETE", `dtc-events/${encodeURIComponent(el.dataset.dtcDel)}`);
          await this.loadDtc();
        } catch (err) {
          this.error = `${this.t("error_prefix")} ${err.message}`;
          this.render();
        }
      });
    });
    root.getElementById("trip-prev")?.addEventListener("click", () => {
      this.tripFilter.offset = Math.max(0, this.tripFilter.offset - this.tripFilter.limit);
      this.loadTrips();
    });
    root.getElementById("trip-next")?.addEventListener("click", () => {
      this.tripFilter.offset += this.tripFilter.limit;
      this.loadTrips();
    });
    root.querySelectorAll("[data-edit-trip]").forEach((el) => {
      el.addEventListener("click", () => {
        const item = (this.tripsData.items || []).find((x) => x.id === el.dataset.editTrip);
        if (item) {
          this.modal = { type: "trip", item };
          this.render();
        }
      });
    });

    // Charges toolbar
    root.getElementById("charge-apply")?.addEventListener("click", () => {
      this.chargeFilter.month = root.getElementById("charge-month").value;
      this.chargeFilter.q = root.getElementById("charge-q").value.trim();
      this.chargeFilter.offset = 0;
      this.loadCharges();
    });
    root.getElementById("charge-month")?.addEventListener("change", (e) => {
      this.chargeFilter.month = e.target.value;
      this.chargeFilter.offset = 0;
      this.loadCharges();
    });
    root.getElementById("charge-export")?.addEventListener("click", () => this.downloadCsv("charges"));
    root.getElementById("charge-prev")?.addEventListener("click", () => {
      this.chargeFilter.offset = Math.max(0, this.chargeFilter.offset - this.chargeFilter.limit);
      this.loadCharges();
    });
    root.getElementById("charge-next")?.addEventListener("click", () => {
      this.chargeFilter.offset += this.chargeFilter.limit;
      this.loadCharges();
    });
    root.querySelectorAll("[data-edit-charge]").forEach((el) => {
      el.addEventListener("click", () => {
        const item = (this.chargesData.items || []).find((x) => x.id === el.dataset.editCharge);
        if (item) {
          this.modal = { type: "charge", item };
          this.render();
        }
      });
    });

    root.querySelectorAll("[data-copy-id]").forEach((el) => {
      el.addEventListener("click", async () => {
        const idVal = el.dataset.copyId || "";
        const ok = await copyTextToClipboard(idVal);
        if (!ok) return;
        const orig = el.textContent;
        el.textContent = this.t("copied_id");
        setTimeout(() => { el.textContent = orig; }, 1200);
      });
    });

    // Costs / Expenses handlers
    root.getElementById("exp-open-add")?.addEventListener("click", () => {
      const odoRaw = this.summary?.latest_sample?.odometer_km ?? this.summary?.latest_snapshot?.odometer_km;
      const defaultOdo = odoRaw !== null && odoRaw !== undefined && !Number.isNaN(Number(odoRaw))
        ? Math.round(Number(odoRaw))
        : "";
      this.modal = {
        type: "expense",
        mode: "create",
        item: {
          date_ms: Date.now(),
          category: "service",
          title: "",
          location: "",
          amount: "",
          currency: "CZK",
          exchange_rate: 1,
          odometer_km: defaultOdo,
          note: "",
        },
      };
      this.render();
    });
    root.querySelectorAll("[data-edit-expense]").forEach((el) => {
      el.addEventListener("click", () => {
        const item = ((this.costsData || {}).expenses || []).find((x) => x.id === el.dataset.editExpense);
        if (item) {
          this.modal = { type: "expense", mode: "edit", item };
          this.render();
        }
      });
    });
    root.querySelectorAll("[data-del-expense]").forEach((el) => {
      el.addEventListener("click", async () => {
        if (!window.confirm(this.t("confirm_delete_expense"))) return;
        try {
          await this.api("DELETE", `expenses/${encodeURIComponent(el.dataset.delExpense)}`);
          await this.loadCosts();
        } catch (e) {
          this.error = `${this.t("costs_delete_failed")} ${e.message}`;
          this.render();
        }
      });
    });

    // Places management
    root.getElementById("pl-add")?.addEventListener("click", async () => {
      const name = root.getElementById("pl-name").value.trim();
      const lat = parseFloat(root.getElementById("pl-lat").value);
      const lon = parseFloat(root.getElementById("pl-lon").value);
      const radius_m = parseFloat(root.getElementById("pl-radius").value) || 150;
      const kind = root.getElementById("pl-kind").value;
      const provider = root.getElementById("pl-provider")?.value.trim() || null;
      const priceRaw = root.getElementById("pl-price")?.value;
      const price_per_kwh = priceRaw !== "" && priceRaw !== undefined ? parseFloat(priceRaw) : null;
      const currency = root.getElementById("pl-currency")?.value || "CZK";
      if (!name || Number.isNaN(lat) || Number.isNaN(lon)) {
        this.error = "Vyplňte název a platné souřadnice lat / lon.";
        this.render();
        return;
      }
      try {
        await this.api("POST", "places", {
          name, lat, lon, radius_m, kind,
          provider,
          price_per_kwh: Number.isNaN(price_per_kwh) ? null : price_per_kwh,
          currency,
        });
        await this.refreshAll();
      } catch (e) {
        this.error = `Uložení místa selhalo: ${e.message}`;
        this.render();
      }
    });
    root.querySelectorAll("[data-edit-place]").forEach((el) => {
      el.addEventListener("click", () => {
        const item = ((this.summary || {}).places || []).find((x) => x.id === el.dataset.editPlace);
        if (item) {
          this.modal = { type: "place", item };
          this.render();
        }
      });
    });
    root.querySelectorAll("[data-del-place]").forEach((el) => {
      el.addEventListener("click", async () => {
        try {
          await this.api("DELETE", `places/${encodeURIComponent(el.dataset.delPlace)}`);
          await this.refreshAll();
        } catch (e) {
          this.error = `Smazání místa selhalo: ${e.message}`;
          this.render();
        }
      });
    });

    // Modal handlers
    root.getElementById("m-cancel")?.addEventListener("click", () => {
      this.modal = null;
      this.render();
    });
    root.getElementById("modal-bg")?.addEventListener("click", (e) => {
      if (e.target.id === "modal-bg") {
        this.modal = null;
        this.render();
      }
    });
    if (this.modal && this.modal.type === "trip") {
      const t = this.modal.item;
      root.getElementById("m-save")?.addEventListener("click", async () => {
        const start_place = root.getElementById("m-start-place").value.trim();
        const end_place = root.getElementById("m-end-place").value.trim();
        const note = root.getElementById("m-note").value.trim();
        try {
          await this.api("PATCH", `trips/${encodeURIComponent(t.id)}`, { start_place, end_place, note });
          this.modal = null;
          await this.loadTrips();
        } catch (e) {
          this.error = `${this.t("save_failed")} ${e.message}`;
          this.render();
        }
      });
      root.getElementById("m-save-start-gps")?.addEventListener("click", async () => {
        const name = root.getElementById("m-start-place").value.trim();
        if (!name) { this.error = this.t("fill_from"); this.render(); return; }
        await this.api("POST", "places", { name, lat: t.start_lat, lon: t.start_lon, radius_m: 150, kind: "general" });
        this.summary = await this.api("GET", "summary");
        await this.loadTrips();
      });
      root.getElementById("m-save-end-gps")?.addEventListener("click", async () => {
        const name = root.getElementById("m-end-place").value.trim();
        if (!name) { this.error = this.t("fill_to"); this.render(); return; }
        await this.api("POST", "places", { name, lat: t.end_lat, lon: t.end_lon, radius_m: 150, kind: "general" });
        this.summary = await this.api("GET", "summary");
        await this.loadTrips();
      });
      root.getElementById("m-delete-trip")?.addEventListener("click", async () => {
        if (!window.confirm(this.t("confirm_delete_trip"))) return;
        try {
          await this.api("DELETE", `trips/${encodeURIComponent(t.id)}`);
          this.modal = null;
          this.summary = await this.api("GET", "summary");
          await this.loadTrips();
        } catch (e) {
          this.error = `${this.t("costs_delete_failed")} ${e.message}`;
          this.render();
        }
      });
    }
    if (this.modal && this.modal.type === "charge") {
      const c = this.modal.item;
      const kwh = Number(c.charged_kwh || 0);
      const updatePreview = () => {
        const prevEl = root.getElementById("m-cost-preview");
        if (!prevEl) return;
        const priceRaw = root.getElementById("m-price")?.value;
        const feeRaw = root.getElementById("m-extra-fee")?.value;
        const rateRaw = root.getElementById("m-ex-rate")?.value;
        const srcCur = root.getElementById("m-currency")?.value || "CZK";
        const tgtCur = root.getElementById("m-target-currency")?.value || "CZK";
        const price = priceRaw !== "" ? parseFloat(priceRaw) : null;
        const fee = feeRaw !== "" ? (parseFloat(feeRaw) || 0) : 0;
        const rate = rateRaw !== "" ? (parseFloat(rateRaw) || 1) : 1;
        if (price === null && fee <= 0) {
          prevEl.textContent = "";
          return;
        }
        const srcTotal = (price !== null && !Number.isNaN(price) ? kwh * price : 0) + fee;
        const tgtTotal = srcTotal * rate;
        if (srcCur === tgtCur && rate === 1) {
          prevEl.textContent = `${this.t("total_cost")}: ${fmtNum(srcTotal, 2)} ${srcCur}`;
        } else {
          prevEl.textContent = `${this.t("total_cost")}: ${fmtNum(srcTotal, 2)} ${srcCur} → ${fmtNum(tgtTotal, 2)} ${tgtCur}`;
        }
      };
      ["m-price", "m-extra-fee", "m-ex-rate", "m-currency", "m-target-currency"].forEach((id) => {
        root.getElementById(id)?.addEventListener("input", updatePreview);
        root.getElementById(id)?.addEventListener("change", updatePreview);
      });
      updatePreview();

      const chargePlaces = (this.chargesData && this.chargesData.charge_places) || [];
      const placeSelect = root.getElementById("m-place-select");
      const placeInput = root.getElementById("m-place");
      placeSelect?.addEventListener("change", () => {
        const val = placeSelect.value;
        if (!placeInput) return;
        if (val === "__new__") {
          placeInput.value = "";
          placeInput.focus();
          return;
        }
        placeInput.value = val;
        if (val) {
          const entry = chargePlaces.find((p) => p.name.toLowerCase() === val.toLowerCase());
          if (entry) {
            const provEl = root.getElementById("m-provider");
            const priceEl = root.getElementById("m-price");
            const curEl = root.getElementById("m-currency");
            if (provEl && !provEl.value.trim() && entry.provider) provEl.value = entry.provider;
            if (priceEl && priceEl.value === "" && entry.price_per_kwh !== null && entry.price_per_kwh !== undefined) {
              priceEl.value = entry.price_per_kwh;
              if (curEl && entry.currency) curEl.value = entry.currency;
            }
            updatePreview();
          }
        }
      });
      placeInput?.addEventListener("input", () => {
        if (!placeSelect) return;
        const val = placeInput.value.trim();
        if (!val) {
          placeSelect.value = "";
          return;
        }
        const entry = chargePlaces.find((p) => p.name.toLowerCase() === val.toLowerCase());
        placeSelect.value = entry ? entry.name : "__new__";
      });

      root.getElementById("m-save")?.addEventListener("click", async () => {
        const place = root.getElementById("m-place").value.trim();
        const provider = root.getElementById("m-provider")?.value.trim() || null;
        const note = root.getElementById("m-note").value.trim();
        const priceRaw = root.getElementById("m-price")?.value;
        const price_per_kwh = priceRaw !== "" && priceRaw !== undefined ? parseFloat(priceRaw) : null;
        const currency = root.getElementById("m-currency")?.value || "CZK";
        const feeRaw = root.getElementById("m-extra-fee")?.value;
        const extra_fee = feeRaw !== "" && feeRaw !== undefined ? (parseFloat(feeRaw) || 0) : 0;
        const rateRaw = root.getElementById("m-ex-rate")?.value;
        const exchange_rate = rateRaw !== "" && rateRaw !== undefined ? (parseFloat(rateRaw) || 1) : 1;
        const target_currency = root.getElementById("m-target-currency")?.value || "CZK";
        const validPrice = price_per_kwh !== null && !Number.isNaN(price_per_kwh) ? price_per_kwh : null;
        const srcTotal = validPrice !== null ? (kwh * validPrice + extra_fee) : (extra_fee > 0 ? extra_fee : null);
        const total_cost = srcTotal !== null ? Math.round(srcTotal * exchange_rate * 100) / 100 : null;
        try {
          await this.api("PATCH", `charges/${encodeURIComponent(c.id)}`, {
            place, note, provider,
            price_per_kwh: validPrice,
            currency,
            extra_fee,
            exchange_rate,
            target_currency,
            total_cost,
          });
          this.modal = null;
          await this.loadCharges();
        } catch (e) {
          this.error = `${this.t("save_failed")} ${e.message}`;
          this.render();
        }
      });
      root.getElementById("m-save-charge-gps")?.addEventListener("click", async () => {
        const name = root.getElementById("m-place").value.trim();
        if (!name) { this.error = this.t("fill_place"); this.render(); return; }
        await this.api("POST", "places", { name, lat: c.lat, lon: c.lon, radius_m: 150, kind: "charger" });
        this.summary = await this.api("GET", "summary");
        await this.loadCharges();
      });
      root.getElementById("m-delete-charge")?.addEventListener("click", async () => {
        if (!window.confirm(this.t("confirm_delete_charge"))) return;
        try {
          await this.api("DELETE", `charges/${encodeURIComponent(c.id)}`);
          this.modal = null;
          this.summary = await this.api("GET", "summary");
          await this.loadCharges();
        } catch (e) {
          this.error = `${this.t("costs_delete_failed")} ${e.message}`;
          this.render();
        }
      });
    }
    if (this.modal && this.modal.type === "expense") {
      const isCreate = this.modal.mode === "create";
      const e = this.modal.item || {};
      const errEl = root.getElementById("me-error");
      const updateExpPreview = () => {
        const prevEl = root.getElementById("me-cost-preview");
        if (!prevEl) return;
        const amtRaw = root.getElementById("me-amount")?.value;
        const amount = amtRaw !== "" && amtRaw !== undefined ? parseFloat(amtRaw) : NaN;
        const cur = root.getElementById("me-currency")?.value || "CZK";
        const rate = parseFloat(root.getElementById("me-rate")?.value) || 1;
        if (Number.isNaN(amount) || amount < 0) {
          prevEl.textContent = "";
          return;
        }
        const converted = amount * rate;
        if (cur === "CZK" && rate === 1) {
          prevEl.textContent = `${this.t("costs_converted_preview")} ${fmtNum(converted, 2)} CZK`;
        } else {
          prevEl.textContent = `${this.t("costs_converted_preview")} ${fmtNum(amount, 2)} ${cur} → ${fmtNum(converted, 2)} CZK`;
        }
      };
      root.getElementById("me-currency")?.addEventListener("change", (ev) => {
        if (ev.target.value === "CZK") {
          const rateInput = root.getElementById("me-rate");
          if (rateInput) rateInput.value = "1";
        }
        updateExpPreview();
      });
      ["me-amount", "me-rate"].forEach((id) => {
        root.getElementById(id)?.addEventListener("input", updateExpPreview);
        root.getElementById(id)?.addEventListener("change", updateExpPreview);
      });
      updateExpPreview();

      root.getElementById("me-save")?.addEventListener("click", async () => {
        const dateStr = root.getElementById("me-date")?.value;
        const category = root.getElementById("me-cat")?.value || "service";
        const title = root.getElementById("me-title")?.value.trim() || "";
        const location = root.getElementById("me-location")?.value.trim() || null;
        const amount = parseFloat(root.getElementById("me-amount")?.value);
        const currency = root.getElementById("me-currency")?.value || "CZK";
        const exchange_rate = parseFloat(root.getElementById("me-rate")?.value) || 1;
        const odoRaw = root.getElementById("me-odo")?.value;
        const odometer_km = odoRaw !== "" && odoRaw !== undefined ? parseFloat(odoRaw) : null;
        const note = root.getElementById("me-note")?.value.trim() || null;
        const date_ms = dateStr ? new Date(`${dateStr}T12:00:00`).getTime() : (e.date_ms || Date.now());
        if (!title || Number.isNaN(amount) || amount < 0 || Number.isNaN(date_ms)) {
          if (errEl) {
            errEl.textContent = this.t("costs_fill_required");
            errEl.style.display = "block";
          }
          return;
        }
        const payload = {
          date_ms, category, title, location, amount, currency,
          exchange_rate, target_currency: "CZK",
          odometer_km: Number.isNaN(odometer_km) ? null : odometer_km,
          note,
        };
        try {
          if (isCreate) {
            await this.api("POST", "expenses", payload);
          } else {
            await this.api("PUT", `expenses/${encodeURIComponent(e.id)}`, payload);
          }
          this.modal = null;
          await this.loadCosts();
        } catch (err) {
          if (errEl) {
            errEl.textContent = `${this.t("costs_save_failed")} ${err.message}`;
            errEl.style.display = "block";
          } else {
            this.error = `${this.t("costs_save_failed")} ${err.message}`;
            this.render();
          }
        }
      });
      root.getElementById("me-delete")?.addEventListener("click", async () => {
        if (!window.confirm(this.t("confirm_delete_expense"))) return;
        try {
          await this.api("DELETE", `expenses/${encodeURIComponent(e.id)}`);
          this.modal = null;
          await this.loadCosts();
        } catch (err) {
          if (errEl) {
            errEl.textContent = `${this.t("costs_delete_failed")} ${err.message}`;
            errEl.style.display = "block";
          } else {
            this.error = `${this.t("costs_delete_failed")} ${err.message}`;
            this.render();
          }
        }
      });
    }
    if (this.modal && this.modal.type === "dtc_note") {
      const r = this.modal.item;
      root.getElementById("mdtc-save")?.addEventListener("click", async () => {
        const note = root.getElementById("mdtc-note")?.value.trim() || null;
        try {
          await this.api("PATCH", `dtc-events/${encodeURIComponent(r.id)}`, { note });
          this.modal = null;
          await this.loadDtc();
        } catch (e) {
          this.error = `${this.t("save_failed")} ${e.message}`;
          this.render();
        }
      });
    }
    if (this.modal && this.modal.type === "place") {
      const p = this.modal.item;
      root.getElementById("mp-save")?.addEventListener("click", async () => {
        const name = root.getElementById("mp-name").value.trim();
        const lat = parseFloat(root.getElementById("mp-lat").value);
        const lon = parseFloat(root.getElementById("mp-lon").value);
        const radius_m = parseFloat(root.getElementById("mp-radius").value) || 150;
        const kind = root.getElementById("mp-kind").value;
        const provider = root.getElementById("mp-provider")?.value.trim() || null;
        const priceRaw = root.getElementById("mp-price")?.value;
        const price_per_kwh = priceRaw !== "" && priceRaw !== undefined ? parseFloat(priceRaw) : null;
        const currency = root.getElementById("mp-currency")?.value || "CZK";
        try {
          await this.api("PUT", `places/${encodeURIComponent(p.id)}`, {
            name, lat, lon, radius_m, kind, provider,
            price_per_kwh: Number.isNaN(price_per_kwh) ? null : price_per_kwh,
            currency,
          });
          this.modal = null;
          await this.refreshAll();
        } catch (e) {
          this.error = `${this.t("save_failed")} ${e.message}`;
          this.render();
        }
      });
    }
  }
}

if (!customElements.get("zoe-telemetry-app")) {
  customElements.define("zoe-telemetry-app", ZoeTelemetryApp);
}
