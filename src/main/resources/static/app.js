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
    const traceSummary = document.getElementById("traceSummary");
    const traceContainer = document.getElementById("traceContainer");
    const refreshTraceBtn = document.getElementById("refreshTraceBtn");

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

    function buildEvidenceLookup(evidenceList) {
        const map = new Map();
        (evidenceList || []).forEach((item) => {
            if (item && item.field) {
                map.set(item.field, item);
            }
        });
        return map;
    }

    function safeHttpUrl(raw) {
        try {
            const u = new URL(raw);
            return u.protocol === "http:" || u.protocol === "https:" ? u.href : null;
        } catch {
            return null;
        }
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
        const evidenceMap = buildEvidenceLookup(data.evidence);

        const row = createEl("div", "message-row bot");
        const avatar = createEl("div", "avatar bot", "AI");
        const card = createEl("div", "profile-card");

        const highFields = [];
        const reviewFields = [];

        FIELD_SPECS.forEach((spec) => {
            const ev = evidenceMap.get(spec.evidenceField);
            const rawVal = company[spec.key];
            const hasVal = Array.isArray(rawVal) ? rawVal.length > 0 : Boolean(rawVal && String(rawVal).trim());
            const confidence = ev ? ev.confidence : null;
            if (confidence === "HIGH" && hasVal) {
                highFields.push({ spec, ev, rawVal });
            } else {
                reviewFields.push({ spec, ev, rawVal, confidence });
            }
        });

        function buildFieldsSection(title, badgeText, badgeCls, items, isReview) {
            const sec = createEl("div");
            const header = createEl("div", "card-section-header");
            header.appendChild(createEl("h2", "", title));
            header.appendChild(createEl("span", `badge ${badgeCls}`, badgeText));
            sec.appendChild(header);

            if (items.length === 0) {
                sec.appendChild(createEl("p", "muted", isReview
                    ? "All fields had high-confidence evidence."
                    : "No high-confidence fields found; please fill in the details below."));
                return sec;
            }

            const grid = createEl("div", "fields-grid");
            items.forEach(({ spec, ev, rawVal, confidence }) => {
                const group = createEl("div", `field-group${spec.fullWidth ? " full-width" : ""}${isReview ? " needs-review" : ""}`);
                const top = createEl("div", "field-top");
                top.appendChild(createEl("span", "field-label", spec.label));
                const confLabel = confidence || "UNVERIFIED";
                const confCls = confLabel === "HIGH" ? "badge-high" : "badge-warn";
                top.appendChild(createEl("span", `badge ${confCls}`, confLabel));
                group.appendChild(top);

                group.appendChild(createFieldControl(spec, rawVal));

                if (ev && ev.sources && ev.sources.length > 0) {
                    const links = createEl("div", "source-links");
                    ev.sources.forEach((src) => {
                        const safe = safeHttpUrl(src);
                        if (!safe) return;
                        const a = createEl("a", "source-pill", src.replace(/^https?:\/\//, ""));
                        a.href = safe;
                        a.target = "_blank";
                        a.rel = "noopener noreferrer";
                        a.title = safe;
                        links.appendChild(a);
                    });
                    if (links.childElementCount > 0) {
                        group.appendChild(links);
                    }
                }

                grid.appendChild(group);
            });
            sec.appendChild(grid);
            return sec;
        }

        card.appendChild(buildFieldsSection(
            "From your site",
            `${highFields.length} HIGH confidence`,
            "badge-high",
            highFields,
            false
        ));

        card.appendChild(buildFieldsSection(
            "Worth a second look",
            `${reviewFields.length} to review`,
            "badge-warn",
            reviewFields,
            true
        ));

        // Products & Services section
        const prodSection = createEl("div");
        const prodHeader = createEl("div", "card-section-header");
        prodHeader.appendChild(createEl("h3", "", "Products & Services"));
        const addProdBtn = createEl("button", "btn btn-small btn-secondary", "+ Add Item");
        addProdBtn.type = "button";
        prodHeader.appendChild(addProdBtn);
        prodSection.appendChild(prodHeader);

        const prodList = createEl("div", "products-list");
        const prodEv = evidenceMap.get("products");
        if (prodEv && prodEv.sources && prodEv.sources.length > 0) {
            const links = createEl("div", "source-links");
            prodEv.sources.forEach((src) => {
                const safe = safeHttpUrl(src);
                if (!safe) return;
                const a = createEl("a", "source-pill", src.replace(/^https?:\/\//, ""));
                a.href = safe;
                a.target = "_blank";
                a.rel = "noopener noreferrer";
                links.appendChild(a);
            });
            if (links.childElementCount > 0) {
                prodSection.appendChild(links);
            }
        }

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
            top.appendChild(createEl("span", `badge ${ev.confidence === "HIGH" ? "badge-high" : "badge-warn"}`, ev.confidence || "UNKNOWN"));
            box.appendChild(top);

            if (ev.sources && ev.sources.length > 0) {
                const links = createEl("div", "source-links");
                ev.sources.forEach((src) => {
                    const safe = safeHttpUrl(src);
                    if (!safe) return;
                    const a = createEl("a", "source-pill", src);
                    a.href = safe;
                    a.target = "_blank";
                    a.rel = "noopener noreferrer";
                    links.appendChild(a);
                });
                box.appendChild(links);
            } else {
                box.appendChild(createEl("span", "muted", "No source URLs"));
            }
            evidenceTableContainer.appendChild(box);
        });
    }

    function renderTrace(trace, wasCached) {
        traceContainer.innerHTML = "";
        if (!trace) {
            traceSummary.textContent = "No LLM trace recorded yet (or run came from pre-existing cache).";
            return;
        }

        const toolCount = Array.isArray(trace.toolCalls) ? trace.toolCalls.length : 0;
        const verifiedCount = Array.isArray(trace.verifiedUrls) ? trace.verifiedUrls.length : 0;
        traceSummary.textContent = `Domain: ${trace.domain} | LLM latency: ${trace.latencyMs} ms | Tool calls: ${toolCount} | Verified URLs: ${verifiedCount}${wasCached ? " (served from cache; showing last research trace)" : ""}`;

        // 1. Flow overview
        const flowBlock = createEl("div", "trace-block");
        flowBlock.appendChild(createEl("h3", "", "1. Execution Flow"));
        const steps = createEl("div", "flow-steps");
        const stepLabels = [
            `Domain: ${trace.domain}`,
            wasCached ? "Cache HIT" : "Cache MISS",
            "Rendered system.v1.st + user.v1.st",
            `${toolCount} Tool Call(s)`,
            trace.repairPrompt ? "JSON Repaired" : "JSON Parsed",
            `Validated (${verifiedCount} URLs)`
        ];
        stepLabels.forEach((lbl, idx) => {
            if (idx > 0) steps.appendChild(createEl("span", "flow-arrow", "→"));
            steps.appendChild(createEl("span", `badge ${idx === 1 && wasCached ? "badge-high" : "badge-primary"}`, lbl));
        });
        flowBlock.appendChild(steps);
        traceContainer.appendChild(flowBlock);

        // 2. System prompt
        const sysBlock = createEl("div", "trace-block");
        sysBlock.appendChild(createEl("h3", "", "2. Input to LLM — System Prompt (system.v1.st)"));
        sysBlock.appendChild(createEl("pre", "code-box compact", trace.systemPrompt || "(empty — GEMINI_API_KEY not configured)"));
        traceContainer.appendChild(sysBlock);

        // 3. User prompt + JSON schema format
        const userBlock = createEl("div", "trace-block");
        userBlock.appendChild(createEl("h3", "", "3. Input to LLM — User Prompt + Schema Format (user.v1.st)"));
        userBlock.appendChild(createEl("pre", "code-box compact", trace.userPrompt || "(empty)"));
        traceContainer.appendChild(userBlock);

        // 4. Tool calls
        const toolsBlock = createEl("div", "trace-block");
        toolsBlock.appendChild(createEl("h3", "", `4. Tool Loop (${toolCount} call(s))`));
        if (toolCount === 0) {
            toolsBlock.appendChild(createEl("span", "muted", "No tool calls recorded."));
        } else {
            trace.toolCalls.forEach((tc) => {
                const item = createEl("div", "tool-step");
                const top = createEl("div", "field-top");
                top.appendChild(createEl("strong", "", `#${tc.sequence} ${tc.toolName}`));
                top.appendChild(createEl("span", "badge badge-neutral", `${tc.latencyMs} ms`));
                item.appendChild(top);
                item.appendChild(createEl("div", "muted", `Args: ${tc.arguments}`));
                item.appendChild(createEl("div", "", `Result: ${tc.resultSummary}`));
                if (tc.urlsRecorded && tc.urlsRecorded.length > 0) {
                    const links = createEl("div", "source-links");
                    tc.urlsRecorded.forEach((u) => {
                        const safe = safeHttpUrl(u);
                        if (!safe) return;
                        const a = createEl("a", "source-pill", u.replace(/^https?:\/\//, ""));
                        a.href = safe;
                        a.target = "_blank";
                        a.rel = "noopener noreferrer";
                        links.appendChild(a);
                    });
                    item.appendChild(links);
                }
                toolsBlock.appendChild(item);
            });
        }
        traceContainer.appendChild(toolsBlock);

        // 5. Raw LLM Output
        const rawBlock = createEl("div", "trace-block");
        rawBlock.appendChild(createEl("h3", "", "5. Raw Output from LLM (before EnrichmentValidator)"));
        rawBlock.appendChild(createEl("pre", "code-box compact", trace.rawLlmOutput || "(empty)"));
        if (trace.repairPrompt) {
            rawBlock.appendChild(createEl("h3", "", "5b. JSON Repair Prompt & Repaired Output"));
            rawBlock.appendChild(createEl("pre", "code-box compact", trace.repairedRawOutput || "(empty)"));
        }
        traceContainer.appendChild(rawBlock);
    }

    async function loadTrace(domain, wasCached) {
        try {
            const url = domain
                ? `${API_BASE}/api/traces/latest?domain=${encodeURIComponent(domain)}`
                : `${API_BASE}/api/traces/latest`;
            const resp = await fetch(url);
            if (!resp.ok) {
                renderTrace(null, wasCached);
                return;
            }
            const trace = await resp.json();
            renderTrace(trace, wasCached);
        } catch {
            renderTrace(null, wasCached);
        }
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
            loadTrace(payload.domain, Boolean(meta.cached));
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

        if (tool === "resolveWorkDomain") {
            const input = createEl("input");
            input.type = "text";
            input.id = "mcpArgEmail";
            input.placeholder = "email (e.g. jane@c1exchange.com)";
            input.value = "jane@c1exchange.com";
            mcpArgFields.appendChild(input);
        } else if (tool === "searchWeb") {
            const q = createEl("input");
            q.type = "text";
            q.id = "mcpArgQuery";
            q.placeholder = "query (e.g. c1exchange.com products)";
            q.value = "c1exchange.com products";

            const max = createEl("input");
            max.type = "number";
            max.id = "mcpArgMax";
            max.min = "1";
            max.max = "10";
            max.value = "3";
            max.placeholder = "maxResults (1-10)";

            mcpArgFields.appendChild(q);
            mcpArgFields.appendChild(max);
        } else if (tool === "fetchPage") {
            const url = createEl("input");
            url.type = "text";
            url.id = "mcpArgUrl";
            url.placeholder = "https://c1exchange.com/about";
            url.value = "https://c1exchange.com";
            mcpArgFields.appendChild(url);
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

    refreshTraceBtn.addEventListener("click", () => {
        loadTrace(null, false);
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
        if (tool === "resolveWorkDomain") {
            args = { email: document.getElementById("mcpArgEmail").value.trim() };
        } else if (tool === "searchWeb") {
            args = {
                query: document.getElementById("mcpArgQuery").value.trim(),
                maxResults: Number(document.getElementById("mcpArgMax").value || 5)
            };
        } else if (tool === "fetchPage") {
            args = { url: document.getElementById("mcpArgUrl").value.trim() };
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
