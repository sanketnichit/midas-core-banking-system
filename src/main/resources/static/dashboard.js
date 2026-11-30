"use strict";
const $ = id => document.getElementById(id);
let token = "", role = "", selected = null, page = 0, generation = 0;
const show = (id, visible) => { $(id).hidden = !visible; };
const put = (id, value) => { $(id).textContent = value ?? "—"; };
const notify = (message, error = false) => { put("notice", message); $("notice").className = error ? "error" : ""; };
function disconnect() {
    generation++; token = ""; role = ""; selected = null; page = 0;
    $("token").value = ""; put("issued", ""); $("credential-id").value = "";
    for (const id of ["account-name","account-id","balance","reconciliation","ledger-detail","pending","failed","health","page","rewards"]) put(id, "");
    $("transactions").replaceChildren();
    for (const id of ["workspace","account-panel","operator-tools","transfer-panel","reward-panel","credential-panel","cash-panel"]) show(id, false);
    show("login", true); put("session", "Disconnected");
}
async function api(path, method = "GET", body, key) {
    const started = generation;
    const headers = {Authorization: "Bearer " + token};
    if (body !== undefined) headers["Content-Type"] = "application/json";
    if (key) headers["Idempotency-Key"] = key;
    const response = await fetch(path, {method, headers, body: body === undefined ? undefined : JSON.stringify(body), cache: "no-store", redirect: "error"});
    if (started !== generation) throw new Error("Session changed");
    if (response.status === 401) { disconnect(); throw new Error("Credential rejected or expired"); }
    if (!response.ok) {
        let detail = "";
        try { detail = (await response.json()).message || ""; } catch (_) {}
        throw new Error("HTTP " + response.status + (detail ? ": " + detail : ""));
    }
    if (response.status === 204) return null;
    const data = await response.json();
    if (started !== generation) throw new Error("Session changed");
    return data;
}
function bind(id, action, event = "click") {
    $(id).addEventListener(event, async e => {
        e.preventDefault(); const started = generation;
        const button = e.submitter || (e.currentTarget.tagName === "BUTTON" ? e.currentTarget : null);
        if (button) button.disabled = true;
        try { await action(); } catch (err) { if (started === generation || !token) notify(err.message, true); }
        finally { if (button && !["prev","next"].includes(id)) button.disabled = false; }
    });
}
const validId = value => {
    if (!/^[1-9][0-9]*$/.test(value) || !Number.isSafeInteger(Number(value))) throw new Error("Enter a valid account ID");
    return Number(value);
};
const money = value => {
    if (!/^\d{1,12}(\.\d{1,2})?$/.test(value)) throw new Error("Use up to 12 digits and 2 decimal places in this console");
    return value;
};
async function operations() {
    const [outbox, health] = await Promise.all([api("/api/operator/operations/outbox"), api("/actuator/health")]);
    put("pending", outbox.pending); put("failed", outbox.pendingWithFailures); put("health", health.status);
}
async function loadAccount(id) {
    const a = await api(role === "customer" ? "/api/customer/account" : "/api/accounts/" + id);
    if (selected !== a.id) { put("issued", ""); $("credential-id").value = ""; }
    selected = a.id; page = 0; put("account-name", a.name); put("account-id", a.id); put("balance", String(a.balance));
    show("account-panel", true); show("credential-panel", role === "operator"); show("cash-panel", role === "operator");
    show("transfer-panel", role === "customer"); show("reward-panel", role === "customer");
    put("reconciliation", "—"); put("ledger-detail", "");
    if (role === "operator") {
        const result = await api("/api/ledger/accounts/" + selected + "/reconciliation");
        put("reconciliation", result.status);
        put("ledger-detail", result.ledgerBalance == null ? "Legacy baseline not yet recorded." : "Journal balance: INR " + result.ledgerBalance + " · Difference: INR " + result.difference);
    } else {
        const rewards = await api("/api/customer/rewards");
        $("rewards").replaceChildren(...rewards.slice(0,10).map(r => {
            const p = document.createElement("p"); p.textContent = "Transaction " + r.transactionId + " · INR " + r.rewardAmount; return p;
        }));
        if (!rewards.length) put("rewards", "No rewards yet.");
    }
    await history(0);
}
async function history(requested) {
    const path = role === "customer" ? "/api/customer/transactions/page" : "/api/accounts/" + selected + "/transactions/page";
    const result = await api(path + "?page=" + requested + "&size=20");
    page = result.page; const rows = result.items.map(t => {
        const tr = document.createElement("tr");
        for (const v of [t.id,t.type,t.accountId,t.recipientAccountId,t.amount,t.status]) {
            const td = document.createElement("td"); td.textContent = v ?? "—"; tr.append(td);
        }
        return tr;
    });
    $("transactions").replaceChildren(...rows); put("page", "Page " + (page + 1));
    $("prev").disabled = page === 0; $("next").disabled = !result.hasNext;
}
bind("connect", async () => {
    token = $("token").value.trim(); $("token").value = ""; role = $("role").value;
    try {
        if (role === "operator") await operations(); else await loadAccount(null);
        show("login", false); show("workspace", true); show("operator-tools", role === "operator");
        put("session", role); notify("Connected");
        $("key").value = crypto.randomUUID(); $("cash-key").value = crypto.randomUUID();
    } catch (err) { disconnect(); throw err; }
}, "submit");
bind("logout", () => { disconnect(); notify("Disconnected"); });
bind("lookup", () => loadAccount(validId($("lookup-id").value)), "submit");
bind("create", async () => {
    const a = await api("/api/accounts", "POST", {name:$("name").value,email:$("email").value,balance:money($("opening").value)});
    $("lookup-id").value = a.id; await loadAccount(a.id); notify("Account created");
}, "submit");
bind("refresh", async () => {
    if (role === "operator") await operations();
    if (selected !== null) await loadAccount(selected);
    notify("Refreshed");
});
bind("issue", async () => {
    const c = await api("/api/operator/credentials/accounts/" + selected, "POST");
    put("issued", "Credential ID: " + c.id + "\nExpires: " + c.expiresAt + "\nToken: " + c.token);
    $("credential-id").value = c.id; notify("Credential issued; copy the token now");
});
bind("revoke", async () => {
    await api("/api/operator/credentials/" + encodeURIComponent($("credential-id").value), "DELETE");
    put("issued", ""); notify("Credential revoked");
}, "submit");
bind("new-key", () => { $("key").value = crypto.randomUUID(); });
bind("transfer", async () => {
    const t = await api("/api/customer/transfers", "POST",
        {recipientAccountId:validId($("recipient").value),amount:money($("amount").value)}, $("key").value);
    await loadAccount(null); notify("Transfer " + t.id + " confirmed. Keep the key for retries.");
}, "submit");
bind("prev", () => history(page - 1));
bind("next", () => history(page + 1));

bind("new-cash-key", () => { $("cash-key").value = crypto.randomUUID(); });
bind("cash", async () => {
    const account = selected;
    await api("/api/accounts/" + account + "/" + $("cash-operation").value, "POST",
        {amount: money($("cash-amount").value)}, $("cash-key").value);
    await loadAccount(account);
    notify("Cash operation confirmed. Keep the key for retries.");
}, "submit");
