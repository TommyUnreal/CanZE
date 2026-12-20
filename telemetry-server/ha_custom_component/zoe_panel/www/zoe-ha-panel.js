import "./zoe-ui.js?v=14";

class ZoeHaPanel extends HTMLElement {
  constructor() {
    super();
    this.attachShadow({ mode: "open" });
    this._hass = null;
    this.shadowRoot.innerHTML = `
      <style>
        :host {
          display: flex;
          flex-direction: column;
          height: 100vh;
          background: var(--primary-background-color, #fafafa);
          color: var(--primary-text-color, #212121);
          font-family: var(--paper-font-body1_-_font-family, system-ui, -apple-system, "Segoe UI", Roboto, sans-serif);
        }
        .ha-bar {
          display: flex;
          align-items: center;
          gap: 12px;
          height: 56px;
          padding: 0 16px;
          background: var(--app-header-background-color, var(--card-background-color, #ffffff));
          color: var(--app-header-text-color, var(--primary-text-color, #212121));
          border-bottom: 1px solid var(--divider-color, rgba(0, 0, 0, 0.12));
          font-size: 20px;
          font-weight: 400;
          flex-shrink: 0;
          box-sizing: border-box;
        }
        .ha-title {
          display: flex;
          align-items: center;
          gap: 10px;
          min-width: 0;
          white-space: nowrap;
          overflow: hidden;
          text-overflow: ellipsis;
        }
        .ha-subtitle {
          font-size: 13px;
          font-weight: 500;
          padding: 2px 8px;
          border-radius: 999px;
          background: rgba(127, 127, 127, 0.14);
          color: inherit;
          opacity: 0.85;
        }
        .menu-btn {
          background: transparent;
          border: none;
          color: inherit;
          width: 40px;
          height: 40px;
          display: inline-flex;
          align-items: center;
          justify-content: center;
          cursor: pointer;
          border-radius: 50%;
          flex-shrink: 0;
          transition: background 0.15s ease;
        }
        .menu-btn:hover {
          background: rgba(127, 127, 127, 0.12);
        }
        .scroll {
          flex: 1;
          overflow-y: auto;
          background: var(--primary-background-color, #fafafa);
        }
      </style>
      <div class="ha-bar">
        <button class="menu-btn" id="toggle-menu" title="Menu" aria-label="Menu">
          <svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
            <line x1="3" y1="6" x2="21" y2="6"></line>
            <line x1="3" y1="12" x2="21" y2="12"></line>
            <line x1="3" y1="18" x2="21" y2="18"></line>
          </svg>
        </button>
        <div class="ha-title">
          <span>Renault ZOE</span>
          <span class="ha-subtitle">Ph1 Q210</span>
        </div>
      </div>
      <div class="scroll">
        <zoe-telemetry-app id="app" embedded-ha></zoe-telemetry-app>
      </div>
    `;
    this.shadowRoot.getElementById("toggle-menu").addEventListener("click", () => {
      this.dispatchEvent(new Event("hass-toggle-menu", { bubbles: true, composed: true }));
    });
  }

  set hass(hass) {
    this._hass = hass;
    const app = this.shadowRoot.getElementById("app");
    if (app) {
      app.setAttribute("data-theme", hass?.themes?.darkMode ? "dark" : "light");
      app.hass = hass;
    }
  }
}

if (!customElements.get("zoe-ha-panel")) {
  customElements.define("zoe-ha-panel", ZoeHaPanel);
}
