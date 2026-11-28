'use strict';

const byId = id => document.getElementById(id);
const form = byId('filters');
const decisions = ['APPROVED', 'REVIEW', 'BLOCKED'];
const explanations = {
    BLACKLISTED_MERCHANT: 'Merchant is on the blocklist',
    HIGH_VELOCITY: 'Account exceeded the transaction frequency limit',
    AMOUNT_EXCEEDED: 'Amount exceeds the configured account limit',
    HIGH_RISK_LOCATION: 'Location matched the configured risk list'
};
const time = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'medium' });
let page = 0;
let filters = new URLSearchParams();
let activeRequest;
let previousSample;
let lastFeed;
const caseDialog = byId('case-dialog');
const caseForm = byId('case-form');
let selectedCase;

function openCase(transactionId) {
    selectedCase = transactionId;
    byId('case-status').textContent = transactionId;
    caseDialog.showModal();
}

async function requestCase(resolve) {
    const transactionId = selectedCase;
    const data = new FormData(caseForm);
    const url = '/api/v1/admin/cases/' + encodeURIComponent(transactionId);
    const headers = { 'X-Admin-Token': data.get('token') };
    const options = { headers };
    if (resolve) {
        headers['Content-Type'] = 'application/json';
        options.method = 'POST';
        options.body = JSON.stringify({ disposition: data.get('disposition'), note: data.get('note') });
    }
    try {
        const response = await fetch(url + (resolve ? '/resolution' : ''), options);
        const result = await response.json();
        if (!caseDialog.open || selectedCase !== transactionId) return;
        byId('case-status').textContent = response.ok
            ? (result.disposition ? result.status + ' · ' + result.disposition + ' · ' + result.note : result.status)
            : result.detail || result.title || 'Case request failed.';
    } catch {
        if (caseDialog.open && selectedCase === transactionId) {
            byId('case-status').textContent = 'Case service unavailable.';
        }
    }
}

byId('close-case').addEventListener('click', () => caseDialog.close());
caseDialog.addEventListener('close', () => caseForm.reset());
byId('check-case').addEventListener('click', () => requestCase(false));
caseForm.addEventListener('submit', event => {
    event.preventDefault();
    requestCase(true);
});

function renderOverview(items) {
    const latestBlock = previousSample && items.find(item =>
        item.decision === 'BLOCKED' && !previousSample.has(item.transactionId));
    if (latestBlock) {
        byId('latest-alert').textContent = 'New blocked transaction · ' + latestBlock.transactionId
            + ' · Risk score ' + latestBlock.riskScore + '/100';
        byId('latest-alert').hidden = false;
    }
    previousSample = new Set(items.map(item => item.transactionId));
    byId('total').textContent = items.length;
    const summary = [];
    for (const decision of decisions) {
        const label = decision.toLowerCase();
        const count = items.filter(item => item.decision === decision).length;
        byId(label).textContent = count;
        byId('distribution').querySelector('.' + label).style.width =
            (items.length ? count * 100 / items.length : 0) + '%';
        summary.push(count + ' ' + label);
    }
    byId('distribution').setAttribute('aria-label', summary.join(', '));
}

function renderFeed(result) {
    byId('page').textContent = 'Page ' + (result.page + 1);
    byId('previous').disabled = result.page === 0;
    byId('next').disabled = !result.hasNext;
    const snapshot = JSON.stringify(result);
    if (snapshot === lastFeed) return;
    lastFeed = snapshot;
    const body = byId('feed');
    body.replaceChildren();
    for (const item of result.items) {
        const row = body.insertRow();
        const id = row.insertCell();
        id.textContent = item.transactionId;
        const details = document.createElement('small');
        details.textContent = item.accountId + ' · ' + time.format(new Date(item.decidedAt));
        id.append(details);
        row.insertCell().textContent = item.merchantId ?? '—';
        row.insertCell().textContent = item.amount == null ? '—' : item.amount.toLocaleString() + ' ' + item.currency;
        const badge = document.createElement('span');
        badge.className = 'decision ' + item.decision.toLowerCase();
        badge.textContent = item.decision;
        const decisionCell = row.insertCell();
        decisionCell.append(badge);
        if (item.decision === 'REVIEW') {
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'case-link';
            button.textContent = 'Open case';
            button.addEventListener('click', () => openCase(item.transactionId));
            decisionCell.append(button);
        }
        row.insertCell().textContent = item.riskScore == null ? '—' : item.riskScore + ' / 100';
        row.insertCell().textContent = (item.reasons ?? []).map(reason => explanations[reason] ?? reason).join(' · ')
            || 'No risk signals triggered';
    }
    if (result.items.length === 0) {
        const empty = body.insertRow().insertCell();
        empty.colSpan = 6;
        empty.textContent = 'No decisions match these filters.';
    }
}

async function read(query, signal) {
    const response = await fetch('/api/v1/transactions?' + query, { cache: 'no-store', signal });
    if (!response.ok) throw new Error('HTTP ' + response.status);
    return response.json();
}

async function refresh() {
    activeRequest?.abort();
    const controller = new AbortController();
    activeRequest = controller;
    const query = new URLSearchParams(filters);
    query.set('page', page);
    try {
        const [overview, feed] = await Promise.all([
            read('size=100', controller.signal), read(query, controller.signal)
        ]);
        if (controller.signal.aborted) return;
        renderOverview(overview.items);
        renderFeed(feed);
        byId('connection').textContent = 'Updating live';
        byId('connection').dataset.live = 'true';
        byId('error').hidden = true;
    } catch (error) {
        if (controller.signal.aborted) return;
        byId('connection').textContent = 'Feed unavailable';
        byId('connection').dataset.live = 'false';
        byId('error').textContent = page === 0
            ? 'Could not refresh the transaction feed. Retrying automatically.'
            : 'Could not refresh this page. Use Refresh to retry.';
        byId('error').hidden = false;
    } finally {
        if (activeRequest === controller) activeRequest = undefined;
    }
}

form.addEventListener('submit', event => {
    event.preventDefault();
    const values = new FormData(form);
    const from = values.get('from');
    const through = values.get('through');
    const filterError = byId('filter-error');
    if (from && through && from > through) {
        filterError.textContent = 'The start date must be on or before the end date.';
        filterError.hidden = false;
        return;
    }
    filterError.hidden = true;
    filters = new URLSearchParams();
    if (from) filters.set('from', new Date(from + 'T00:00:00Z').toISOString());
    if (through) {
        const end = new Date(through + 'T00:00:00Z');
        end.setUTCDate(end.getUTCDate() + 1);
        filters.set('before', end.toISOString());
    }
    if (values.get('term').trim()) filters.set(values.get('field'), values.get('term').trim());
    if (values.get('decision')) filters.set('decision', values.get('decision'));
    page = 0;
    refresh();
});

function changePage(offset) {
    page += offset;
    byId('previous').disabled = true;
    byId('next').disabled = true;
    refresh();
}
byId('previous').addEventListener('click', () => changePage(-1));
byId('next').addEventListener('click', () => changePage(1));
byId('refresh').addEventListener('click', refresh);
refresh();
setInterval(() => {
    if (page === 0 && !activeRequest) refresh();
}, 3000);
