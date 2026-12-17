(() => {
    const INDUSTRIES = [
        "ADVERTISING_TECHNOLOGY",
        "ARTIFICIAL_INTELLIGENCE",
        "CYBERSECURITY",
        "ECOMMERCE_AND_RETAIL",
        "EDUCATION",
        "ENERGY_AND_UTILITIES",
        "FINANCIAL_SERVICES",
        "HEALTHCARE",
        "LOGISTICS_AND_SUPPLY_CHAIN",
        "MANUFACTURING",
        "MEDIA_AND_ENTERTAINMENT",
        "PROFESSIONAL_SERVICES",
        "REAL_ESTATE",
        "SOFTWARE_AND_TECHNOLOGY",
        "TELECOMMUNICATIONS",
        "OTHER"
    ];

    const COMPANY_TYPES = [
        "SAAS",
        "AGENCY",
        "MARKETPLACE",
        "ENTERPRISE",
        "CONSULTANCY",
        "ECOMMERCE",
        "HARDWARE",
        "NON_PROFIT",
        "GOVERNMENT",
        "OTHER"
    ];

    const COMPANY_SIZES = [
        "SIZE_1_10",
        "SIZE_11_50",
        "SIZE_51_200",
        "SIZE_201_500",
        "SIZE_501_1000",
        "SIZE_1001_5000",
        "SIZE_5000_PLUS"
    ];

    const BUSINESS_MODELS = [
        "B2B",
        "B2C",
        "B2B2C",
        "MARKETPLACE",
        "D2C",
        "OTHER"
    ];

    const PRODUCT_TYPES = ["PRODUCT", "SERVICE"];

    const FIELD_SPECS = [
        { key: "name", evidenceField: "company.name", label: "Company Name", type: "text" },
        { key: "domain", evidenceField: "company.domain", label: "Domain", type: "text" },
        { key: "industry", evidenceField: "company.industry", label: "Industry", type: "select", options: INDUSTRIES },
        { key: "subIndustry", evidenceField: "company.subIndustry", label: "Sub-Industry", type: "text" },
        { key: "companyType", evidenceField: "company.companyType", label: "Company Type", type: "select", options: COMPANY_TYPES },
        { key: "companySize", evidenceField: "company.companySize", label: "Company Size", type: "select", options: COMPANY_SIZES },
        { key: "businessModel", evidenceField: "company.businessModel", label: "Business Model", type: "select", options: BUSINESS_MODELS },
        { key: "headquartersCountry", evidenceField: "company.headquartersCountry", label: "HQ Country", type: "text" },
        { key: "headquartersCity", evidenceField: "company.headquartersCity", label: "HQ City", type: "text" },
        { key: "operatingRegions", evidenceField: "company.operatingRegions", label: "Operating Regions (comma-separated)", type: "csv", fullWidth: true },
        { key: "description", evidenceField: "company.description", label: "Description", type: "textarea", fullWidth: true }
    ];

    const chatMessages = document.getElementById("chatMessages");
    const chatForm = document.getElementById("chatForm");
    const emailInput = document.getElementById("emailInput");
    const sendBtn = document.getElementById("sendBtn");
    const resetChatBtn = document.getElementById("resetChatBtn");
    const toggleInspectorBtn = document.getElementById("toggleInspectorBtn");
    const inspectorPane = document.getElementById("inspectorPane");
    const rawJsonOutput = document.getElementById("rawJsonOutput");
    const jsonMetaSummary = document.getElementById("jsonMetaSummary");
    const copyJsonBtn = document.getElementById("copyJsonBtn");
    const evidenceTableContainer = document.getElementById("evidenceTableContainer");

    const mcpConnectBtn = document.getElementById("mcpConnectBtn");
    const mcpSessionBadge = document.getElementById("mcpSessionBadge");
    const mcpToolForm = document.getElementById("mcpToolForm");
    const mcpToolSelect = document.getElementById("mcpToolSelect");
    const mcpArgFields = document.getElementById("mcpArgFields");
    const mcpOutput = document.getElementById("mcpOutput");
    const mcpRunBtn = document.getElementById("mcpRunBtn");

    const API_BASE = window.location.port === "8081" ? "" : "http://localhost:8081";

    let busy = false;
    let lastJsonText = "";
    let mcpSessionId = null;
    let mcpRpcId = 1;

    function createEl(tag, className, text) {
        const el = document.createElement(tag);
        if (className) el.className = className;
        if (text !== undefined && text !== null) el.textContent = text;
        return el;
    }

    function scrollToBottom() {
        chatMessages.scrollTop = chatMessages.scrollHeight;
    }

    function addMessage(role, text, options = {}) {
        const row = createEl("div", `message-row ${role}`);
        const avatar = createEl("div", `avatar ${role}`, role === "bot" ? "AI" : "You");
        const bubble = createEl("div", `bubble${options.error ? " error" : ""}`);
        bubble.appendChild(createEl("div", "", text));

        if (options.badges && options.badges.length > 0) {
            const meta = createEl("div", "bubble-meta");
            options.badges.forEach((b) => {
                meta.appendChild(createEl("span", `badge ${b.cls || "badge-neutral"}`, b.label));
            });
            bubble.appendChild(meta);
        }

        if (role === "bot") {
            row.appendChild(avatar);
            row.appendChild(bubble);
        } else {
            row.appendChild(bubble);
            row.appendChild(avatar);
        }

        chatMessages.appendChild(row);
        scrollToBottom();
        return row;
    }

    function addLoadingMessage(email) {
        const row = createEl("div", "message-row bot");
        const avatar = createEl("div", "avatar bot", "AI");
        const bubble = createEl("div", "bubble");
        const inner = createEl("div", "researching-row");
        const spinner = createEl("div", "spinner");
        const label = createEl("span", "", `Researching ${email} via MCP tools (Tavily + web fetch)... 0.0s`);
        inner.appendChild(spinner);
        inner.appendChild(label);
        bubble.appendChild(inner);
        row.appendChild(avatar);
        row.appendChild(bubble);
        chatMessages.appendChild(row);
        scrollToBottom();

        const startedAt = performance.now();
        const timer = setInterval(() => {
            const secs = ((performance.now() - startedAt) / 1000).toFixed(1);
            label.textContent = `Researching ${email} via MCP tools (Tavily + web fetch)... ${secs}s`;
        }, 100);

        return {
            remove() {
                clearInterval(timer);
                row.remove();
            }
        };
    }

    function safeHttpUrl(raw) {
        try {
            const u = new URL(raw);
            return u.protocol === "http:" || u.protocol === "https:" ? u.href : null;
        } catch {
            return null;
        }
    }

    function appendSourcePills(container, ev, fullUrl = false) {
        if (!ev) return false;
        const verified = Array.isArray(ev.sources) ? ev.sources : [];
        const unverified = Array.isArray(ev.unverifiedSources) ? ev.unverifiedSources : [];
        if (verified.length === 0 && unverified.length === 0) return false;

        const links = createEl("div", "source-links");
        verified.forEach((src) => {
            const safe = safeHttpUrl(src);
            if (!safe) return;
            const a = createEl("a", "source-pill", fullUrl ? src : src.replace(/^https?:\/\//, ""));
            a.href = safe;
            a.target = "_blank";
            a.rel = "noopener noreferrer";
            a.title = `Verified source: ${safe}`;
            links.appendChild(a);
        });
        unverified.forEach((src) => {
            const safe = safeHttpUrl(src);
            if (!safe) return;
            const label = (fullUrl ? src : src.replace(/^https?:\/\//, "")) + " (unverified)";
            const a = createEl("a", "source-pill unverified", label);
            a.href = safe;
            a.target = "_blank";
            a.rel = "noopener noreferrer";
            a.title = `Unverified LLM citation (not observed in searchWeb/fetchPage): ${safe}`;
            links.appendChild(a);
        });

        if (links.childElementCount === 0) return false;
        container.appendChild(links);
        return true;
    }

    function createFieldControl(spec, value) {
        if (spec.type === "textarea") {
            const ta = createEl("textarea", "field-textarea");
            ta.value = value || "";
            ta.dataset.fieldKey = spec.key;
            return ta;
        }
        if (spec.type === "select") {
            const sel = createEl("select", "field-select");
            sel.dataset.fieldKey = spec.key;
            const blank = createEl("option", "", "-- Select --");
            blank.value = "";
            sel.appendChild(blank);
            spec.options.forEach((opt) => {
                const optionEl = createEl("option", "", opt);
                optionEl.value = opt;
                if (value === opt) optionEl.selected = true;
                sel.appendChild(optionEl);
            });
            return sel;
        }
        const input = createEl("input", "field-input");
        input.type = "text";
        input.dataset.fieldKey = spec.key;
        if (spec.type === "csv") {
            input.value = Array.isArray(value) ? value.join(", ") : (value || "");
        } else {
            input.value = value || "";
        }
        return input;
    }

    function renderProfileCard(data) {
        const company = data.company || {};

        const row = createEl("div", "message-row bot");
        const avatar = createEl("div", "avatar bot", "AI");
        const card = createEl("div", "profile-card");

        const companySection = createEl("div");
        const companyHeader = createEl("div", "card-section-header");
        companyHeader.appendChild(createEl("h2", "", "Company Profile"));
        companySection.appendChild(companyHeader);

        const grid = createEl("div", "fields-grid");
        FIELD_SPECS.forEach((spec) => {
            const rawVal = company[spec.key];
            const group = createEl("div", `field-group${spec.fullWidth ? " full-width" : ""}`);
            const top = createEl("div", "field-top");
            top.appendChild(createEl("span", "field-label", spec.label));
            group.appendChild(top);

            group.appendChild(createFieldControl(spec, rawVal));

            grid.appendChild(group);
        });
        companySection.appendChild(grid);
        card.appendChild(companySection);

        // Products & Services section
        const prodSection = createEl("div");
        const prodHeader = createEl("div", "card-section-header");
        prodHeader.appendChild(createEl("h3", "", "Products & Services"));
        const addProdBtn = createEl("button", "btn btn-small btn-secondary", "+ Add Item");
        addProdBtn.type = "button";
        prodHeader.appendChild(addProdBtn);
        prodSection.appendChild(prodHeader);

        const prodList = createEl("div", "products-list");

        function addProductRow(prod = { name: "", description: "", type: "PRODUCT" }) {
            const item = createEl("div", "product-item");
            const topRow = createEl("div", "product-row-top");

            const nameInput = createEl("input", "field-input");
            nameInput.type = "text";
            nameInput.placeholder = "Product or service name";
            nameInput.value = prod.name || "";
            nameInput.dataset.prodField = "name";

            const typeSelect = createEl("select", "field-select");
            typeSelect.dataset.prodField = "type";
            PRODUCT_TYPES.forEach((t) => {
                const o = createEl("option", "", t);
                o.value = t;
                if (prod.type === t) o.selected = true;
                typeSelect.appendChild(o);
            });

            const removeBtn = createEl("button", "btn btn-small btn-ghost", "Remove");
            removeBtn.type = "button";
            removeBtn.addEventListener("click", () => item.remove());

            topRow.appendChild(nameInput);
            topRow.appendChild(typeSelect);
            topRow.appendChild(removeBtn);

            const descInput = createEl("textarea", "field-textarea");
            descInput.placeholder = "Short description";
            descInput.value = prod.description || "";
            descInput.dataset.prodField = "description";

            item.appendChild(topRow);
            item.appendChild(descInput);
            prodList.appendChild(item);
        }

        const initialProducts = Array.isArray(data.products) ? data.products : [];
        if (initialProducts.length === 0) {
            addProductRow();
        } else {
            initialProducts.forEach(addProductRow);
        }

        addProdBtn.addEventListener("click", () => addProductRow());
        prodSection.appendChild(prodList);
        card.appendChild(prodSection);

        const footer = createEl("div", "card-footer");
        const statusNote = createEl("span", "muted", `Domain: ${data.domain || "unknown"}`);
        const confirmBtn = createEl("button", "btn btn-primary", "Confirm & Save Profile");
        confirmBtn.type = "button";

        confirmBtn.addEventListener("click", () => {
            const collected = {};
            card.querySelectorAll("[data-field-key]").forEach((el) => {
                const key = el.dataset.fieldKey;
                if (key === "operatingRegions") {
                    collected[key] = el.value.split(",").map((s) => s.trim()).filter(Boolean);
                } else {
                    collected[key] = el.value.trim() || null;
                }
            });
            const products = [];
            prodList.querySelectorAll(".product-item").forEach((item) => {
                const name = item.querySelector('[data-prod-field="name"]').value.trim();
                const type = item.querySelector('[data-prod-field="type"]').value;
                const description = item.querySelector('[data-prod-field="description"]').value.trim();
                if (name || description) {
                    products.push({ name, type, description });
                }
            });

            confirmBtn.disabled = true;
            confirmBtn.textContent = "Confirmed";
            addMessage("user", `Confirmed company profile for ${collected.name || data.domain} (${products.length} products/services).`);
            addMessage("bot", "Onboarding profile locked in! Enter another work email anytime to test another company.", {
                badges: [{ label: "READY", cls: "badge-high" }]
            });
            updateInspector({ confirmedProfile: collected, confirmedProducts: products }, "Confirmed edits snapshot");
        });

        footer.appendChild(statusNote);
        footer.appendChild(confirmBtn);
        card.appendChild(footer);

        row.appendChild(avatar);
        row.appendChild(card);
        chatMessages.appendChild(row);
        scrollToBottom();
    }

    function updateInspector(data, summaryOverride) {
        lastJsonText = JSON.stringify(data, null, 2);
        rawJsonOutput.textContent = lastJsonText;
        copyJsonBtn.disabled = false;

        if (summaryOverride) {
            jsonMetaSummary.textContent = summaryOverride;
            return;
        }

        const meta = data.meta || {};
        jsonMetaSummary.textContent = `${data.domain || "-"} | ${meta.provider || "-"} / ${meta.model || "-"} | cached=${Boolean(meta.cached)}`;

        evidenceTableContainer.innerHTML = "";
        const evList = Array.isArray(data.evidence) ? data.evidence : [];
        if (evList.length === 0) {
            evidenceTableContainer.textContent = "No field evidence returned.";
            return;
        }

        evList.forEach((ev) => {
            const box = createEl("div", "evidence-item");
            const top = createEl("div", "field-top");
            top.appendChild(createEl("strong", "", ev.field));
            const srcCount = Array.isArray(ev.sources) ? ev.sources.length : 0;
            const unverifiedCount = Array.isArray(ev.unverifiedSources) ? ev.unverifiedSources.length : 0;
            const badgeText = unverifiedCount > 0
                ? `${srcCount} verified, ${unverifiedCount} unverified`
                : `${srcCount} source${srcCount === 1 ? "" : "s"}`;
            const badgeCls = unverifiedCount > 0 ? "badge-warn" : (srcCount > 0 ? "badge-high" : "badge-neutral");
            top.appendChild(createEl("span", `badge ${badgeCls}`, badgeText));
            box.appendChild(top);

            if (!appendSourcePills(box, ev, true)) {
                box.appendChild(createEl("span", "muted", "No source URLs"));
            }
            evidenceTableContainer.appendChild(box);
        });
    }

    async function handleEmailSubmit(rawEmail) {
        const email = rawEmail.trim();
        if (!email || busy) return;

        busy = true;
        sendBtn.disabled = true;
        emailInput.value = "";
        addMessage("user", email);
        const loader = addLoadingMessage(email);
        const startedAt = performance.now();

        try {
            const resp = await fetch(`${API_BASE}/api/enrich`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ email })
            });
            const elapsedMs = Math.round(performance.now() - startedAt);
            const payload = await resp.json().catch(() => ({}));
            loader.remove();

            if (!resp.ok) {
                updateInspector(payload, `HTTP ${resp.status} (${elapsedMs} ms)`);
                addMessage("bot", payload.message || `Request failed with HTTP ${resp.status}.`, {
                    error: true,
                    badges: [
                        { label: `HTTP ${resp.status}`, cls: "badge-warn" },
                        { label: payload.code || "ERROR", cls: "badge-neutral" },
                        { label: `${elapsedMs} ms`, cls: "badge-neutral" }
                    ]
                });
                return;
            }

            updateInspector(payload);
            const meta = payload.meta || {};
            const hasCompany = payload.company && (payload.company.name || payload.company.description);
            const summaryText = hasCompany
                ? `Found profile details for ${payload.company.name || payload.domain}. Review the extracted fields below before confirming.`
                : `I couldn't find enough verified info for ${payload.domain}. Please fill in your company details manually below.`;

            addMessage("bot", summaryText, {
                badges: [
                    { label: `${elapsedMs} ms`, cls: "badge-primary" },
                    { label: meta.cached ? "CACHED" : "LIVE", cls: meta.cached ? "badge-high" : "badge-warn" },
                    { label: `${meta.provider || "unknown"} (${meta.model || "-"})`, cls: "badge-neutral" }
                ]
            });

            renderProfileCard(payload);
        } catch (err) {
            loader.remove();
            addMessage("bot", `Network error calling /api/enrich: ${err.message}`, { error: true });
        } finally {
            busy = false;
            sendBtn.disabled = false;
            emailInput.focus();
        }
    }

    function renderMcpArgs() {
        const tool = mcpToolSelect.value;
        mcpArgFields.innerHTML = "";

        if (tool === "enrichCompany") {
            const input = createEl("input");
            input.type = "text";
            input.id = "mcpArgEmail";
            input.placeholder = "email (e.g. jane@c1exchange.com)";
            input.value = "jane@c1exchange.com";
            mcpArgFields.appendChild(input);
        } else if (tool === "enrichCompanyByDomain") {
            const input = createEl("input");
            input.type = "text";
            input.id = "mcpArgDomain";
            input.placeholder = "domain (e.g. c1exchange.com)";
            input.value = "c1exchange.com";
            mcpArgFields.appendChild(input);
        }
    }

    function parseMcpBody(text) {
        const trimmed = text.trim();
        if (!trimmed) return null;
        if (trimmed.startsWith("{")) {
            return JSON.parse(trimmed);
        }
        const dataLines = trimmed
            .split(/\r?\n/)
            .filter((line) => line.startsWith("data:"))
            .map((line) => line.slice(5).trim());
        if (dataLines.length > 0) {
            return JSON.parse(dataLines[dataLines.length - 1]);
        }
        return trimmed;
    }

    async function mcpPost(body) {
        const headers = {
            "Content-Type": "application/json",
            "Accept": "application/json, text/event-stream"
        };
        if (mcpSessionId) {
            headers["Mcp-Session-Id"] = mcpSessionId;
        }
        const resp = await fetch(`${API_BASE}/mcp`, {
            method: "POST",
            headers,
            body: JSON.stringify(body)
        });
        const newSession = resp.headers.get("Mcp-Session-Id");
        if (newSession) {
            mcpSessionId = newSession;
            mcpSessionBadge.textContent = `MCP: ${mcpSessionId.slice(0, 8)}...`;
            mcpSessionBadge.className = "badge badge-high";
        }
        const text = await resp.text();
        if (!resp.ok) {
            throw new Error(`HTTP ${resp.status}: ${text}`);
        }
        return parseMcpBody(text);
    }

    async function ensureMcpInitialized() {
        if (mcpSessionId) return;
        await mcpPost({
            jsonrpc: "2.0",
            id: mcpRpcId++,
            method: "initialize",
            params: {
                protocolVersion: "2025-03-26",
                capabilities: {},
                clientInfo: { name: "onboarding-chat-ui", version: "1.0.0" }
            }
        });
        await mcpPost({
            jsonrpc: "2.0",
            method: "notifications/initialized"
        });
    }

    function startChat() {
        chatMessages.innerHTML = "";
        addMessage(
            "bot",
            "Hi! Share your work email and I'll look up your company profile, products, and sources so you can review and confirm them.",
            { badges: [{ label: "POST /api/enrich", cls: "badge-primary" }] }
        );
        emailInput.focus();
    }

    chatForm.addEventListener("submit", (e) => {
        e.preventDefault();
        handleEmailSubmit(emailInput.value);
    });

    document.querySelectorAll(".chip").forEach((chip) => {
        chip.addEventListener("click", () => {
            handleEmailSubmit(chip.dataset.email || "");
        });
    });

    resetChatBtn.addEventListener("click", startChat);

    toggleInspectorBtn.addEventListener("click", () => {
        const hidden = inspectorPane.classList.toggle("hidden");
        toggleInspectorBtn.textContent = hidden ? "Show Inspector" : "Hide Inspector";
    });

    copyJsonBtn.addEventListener("click", async () => {
        if (!lastJsonText) return;
        await navigator.clipboard.writeText(lastJsonText);
        copyJsonBtn.textContent = "Copied";
        setTimeout(() => { copyJsonBtn.textContent = "Copy"; }, 1200);
    });

    document.querySelectorAll(".tab-btn").forEach((btn) => {
        btn.addEventListener("click", () => {
            const target = btn.dataset.tab;
            document.querySelectorAll(".tab-btn").forEach((b) => b.classList.toggle("active", b === btn));
            document.querySelectorAll(".tab-panel").forEach((p) => p.classList.toggle("active", p.id === `tab-${target}`));
        });
    });

    mcpToolSelect.addEventListener("change", renderMcpArgs);

    mcpConnectBtn.addEventListener("click", async () => {
        mcpConnectBtn.disabled = true;
        mcpOutput.textContent = "Initializing MCP session...";
        try {
            mcpSessionId = null;
            await ensureMcpInitialized();
            const listRes = await mcpPost({
                jsonrpc: "2.0",
                id: mcpRpcId++,
                method: "tools/list"
            });
            mcpOutput.textContent = JSON.stringify(listRes, null, 2);
        } catch (err) {
            mcpSessionId = null;
            mcpSessionBadge.textContent = "MCP: Error";
            mcpSessionBadge.className = "badge badge-warn";
            mcpOutput.textContent = err.message;
        } finally {
            mcpConnectBtn.disabled = false;
        }
    });

    mcpToolForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        mcpRunBtn.disabled = true;
        const tool = mcpToolSelect.value;
        let args = {};
        if (tool === "enrichCompany") {
            args = { email: document.getElementById("mcpArgEmail").value.trim() };
        } else if (tool === "enrichCompanyByDomain") {
            args = { domain: document.getElementById("mcpArgDomain").value.trim() };
        }

        mcpOutput.textContent = `Calling ${tool}...`;
        try {
            await ensureMcpInitialized();
            const res = await mcpPost({
                jsonrpc: "2.0",
                id: mcpRpcId++,
                method: "tools/call",
                params: { name: tool, arguments: args }
            });
            mcpOutput.textContent = JSON.stringify(res, null, 2);
        } catch (err) {
            mcpOutput.textContent = err.message;
        } finally {
            mcpRunBtn.disabled = false;
        }
    });

    renderMcpArgs();
    startChat();
})();
