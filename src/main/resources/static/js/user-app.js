(() => {
    const view = document.body.dataset.userView;
    const csrfToken = document.querySelector('meta[name="_csrf"]')?.content;
    const csrfHeader = document.querySelector('meta[name="_csrf_header"]')?.content || 'X-CSRF-TOKEN';
    const toast = document.querySelector('.toast');
    let toastTimer;
    let currentIncidents = [];

    const escapeStatus = (status) => ['OPEN', 'ACKNOWLEDGED', 'RESOLVED'].includes(status) ? status.toLowerCase() : 'unknown';
    const dateValue = (value) => value ? new Date(value) : null;
    const formatDate = (value) => {
        const date = dateValue(value);
        return date && !Number.isNaN(date.getTime())
            ? new Intl.DateTimeFormat(undefined, {dateStyle: 'medium', timeStyle: 'short'}).format(date)
            : '—';
    };
    const element = (tag, className, text) => {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text !== undefined && text !== null) node.textContent = String(text);
        return node;
    };
    const showToast = (message, isError = false) => {
        if (!toast) return;
        toast.textContent = message;
        toast.classList.toggle('toast-error', isError);
        toast.classList.add('toast-visible');
        window.clearTimeout(toastTimer);
        toastTimer = window.setTimeout(() => toast.classList.remove('toast-visible'), 3400);
    };
    const api = async (url, options = {}) => {
        const headers = new Headers(options.headers || {});
        headers.set('Accept', 'application/json');
        if (options.body) headers.set('Content-Type', 'application/json');
        if (csrfToken && ['POST', 'PUT', 'PATCH', 'DELETE'].includes((options.method || 'GET').toUpperCase())) {
            headers.set(csrfHeader, csrfToken);
        }
        const response = await fetch(url, {...options, headers, credentials: 'same-origin'});
        if (response.status === 401) throw new Error('Your session has expired. Please sign in again.');
        if (response.status === 403) throw new Error('You are not authorized to access this incident.');
        if (!response.ok) {
            let message = `Request failed (${response.status}).`;
            try {
                const body = await response.json();
                message = body.message || body.error || message;
            } catch (_) { /* Non-JSON error response. */ }
            throw new Error(message);
        }
        if (response.status === 204) return null;
        return response.json();
    };
    const setLoading = (container, message = 'Loading incidents…') => {
        container.replaceChildren(element('div', 'loading-state', message));
    };
    const setError = (container, error, retry) => {
        const state = element('div', 'error-state');
        state.append(element('strong', '', 'We could not load this information.'), element('p', '', error.message));
        const actions = element('div', 'error-actions');
        if (error.message.includes('session has expired')) {
            const login = element('a', 'button button-primary', 'Sign in again');
            login.href = '/login';
            actions.append(login);
        } else if (retry) {
            const button = element('button', 'button button-quiet', 'Try again');
            button.type = 'button';
            button.addEventListener('click', retry);
            actions.append(button);
        }
        state.append(actions);
        container.replaceChildren(state);
    };
    const statusBadge = (status) => element(`span`, `status-badge status-${escapeStatus(status)}`, status || 'UNKNOWN');

    const metadata = (label, value) => {
        const item = element('div', 'meta-item');
        item.append(element('dt', '', label), element('dd', '', value || '—'));
        return item;
    };

    const renderEvents = (incident) => {
        const details = element('details', 'history-details');
        const summary = element('summary', '', 'Incident history');
        details.append(summary);
        const list = element('ol', 'event-list');
        (incident.events || []).forEach((event) => {
            const row = element('li', 'event-row');
            const headline = element('div', 'event-headline');
            headline.append(element('strong', '', (event.eventType || 'EVENT').replaceAll('_', ' ')),
                element('time', '', formatDate(event.createdAt)));
            row.append(headline, element('p', '', event.description || 'No details recorded.'));
            list.append(row);
        });
        if (!(incident.events || []).length) list.append(element('li', 'empty-event', 'No history recorded.'));
        details.append(list);
        return details;
    };

    const renderIncident = (incident, source) => {
        const card = element('article', `incident-card status-edge-${escapeStatus(incident.status)}`);
        card.dataset.incidentId = incident.id;
        card.dataset.search = [incident.description, incident.errorCode, incident.serviceName, incident.teamName]
            .filter(Boolean).join(' ').toLowerCase();

        const heading = element('div', 'incident-card-heading');
        const titleBlock = element('div', 'incident-title-block');
        titleBlock.append(element('h3', '', incident.description || 'Incident without description'),
            element('span', 'error-code', incident.errorCode || 'No error code'));
        heading.append(titleBlock, statusBadge(incident.status));
        card.append(heading);

        const meta = element('dl', 'incident-meta');
        meta.append(metadata('Affected service', incident.serviceName),
            metadata('Team', incident.teamName),
            metadata('Created', formatDate(incident.createdAt)),
            metadata('Resolved', formatDate(incident.resolvedAt)),
            metadata('Assigned to', incident.assignedUserName || 'Unassigned'),
            metadata('Escalation level', incident.currentEscalationLevel ?? '—'));
        card.append(meta);

        if (incident.status === 'OPEN') {
            const countdown = element('div', incident.nextEscalationAt ? 'countdown' : 'countdown countdown-muted');
            if (incident.nextEscalationAt) {
                countdown.dataset.countdown = '';
                countdown.dataset.deadline = incident.nextEscalationAt;
                countdown.dataset.remainingSeconds = String(incident.acknowledgementSecondsRemaining || 0);
                countdown.dataset.startedAt = String(Date.now());
                countdown.append(element('span', 'countdown-mark', '◷'),
                    element('span', '', 'Acknowledgement deadline'), element('strong', 'countdown-value', '…'));
            } else {
                countdown.append(element('span', 'countdown-mark', '◷'),
                    element('span', '', 'No further escalation is configured'));
            }
            card.append(countdown);
        }

        const footer = element('div', 'incident-card-footer');
        const actions = element('div', 'incident-actions');
        if ((source === 'INCOMING' || source === 'dashboard') && incident.status === 'OPEN') {
            actions.append(actionButton('acknowledge', 'Acknowledge', 'button-primary'));
            if (source === 'INCOMING') actions.append(actionButton('reject', 'Reject', 'button-danger-outline'));
        }
        if (source === 'ACTIVE' && incident.status !== 'RESOLVED') {
            if (incident.status === 'OPEN') actions.append(actionButton('acknowledge', 'Acknowledge', 'button-primary'));
            actions.append(actionButton('resolve', 'Resolve incident', 'button-quiet'));
        }
        if (source === 'dashboard') {
            const link = element('a', 'button button-quiet', 'View details');
            link.href = '/user/active';
            actions.append(link);
        }
        footer.append(renderEvents(incident), actions);
        card.append(footer);
        return card;
    };

    const actionButton = (action, label, className) => {
        const button = element('button', `button ${className}`, label);
        button.type = 'button';
        button.dataset.action = action;
        return button;
    };

    const renderList = (container, incidents, source) => {
        currentIncidents = incidents;
        if (!incidents.length) {
            const empty = element('div', 'empty-state');
            empty.append(element('span', 'empty-icon', source === 'INCOMING' ? '✓' : '◌'),
                element('h3', '', source === 'INCOMING' ? 'You are all caught up' : 'No incidents found'),
                element('p', '', source === 'INCOMING'
                    ? 'There are no incidents waiting for your acknowledgement.'
                    : 'Incidents assigned to you will appear here.'));
            container.replaceChildren(empty);
            return;
        }
        container.replaceChildren(...incidents.map((incident) => renderIncident(incident, source)));
        updateCountdowns();
        applyResolvedControls();
    };

    const loadIncidents = async (silent = false) => {
        const container = document.querySelector('[data-incident-list]');
        const source = container?.dataset.source;
        if (!container || !source) return;
        if (!silent) setLoading(container);
        try {
            const result = source === 'dashboard'
                ? await api('/api/user/dashboard')
                : await api(`/api/user/incidents?view=${encodeURIComponent(source)}`);
            if (source === 'dashboard') {
                ['myAssignedIncidents', 'incomingIncidents', 'myAcknowledgedIncidents', 'myResolvedIncidents']
                    .forEach((key) => {
                        const stat = document.querySelector(`[data-stat="${key}"]`);
                        if (stat) stat.textContent = result[key];
                    });
                renderList(container, result.recentIncidents || [], source);
            } else {
                renderList(container, result, source);
            }
        } catch (error) {
            setError(container, error, loadIncidents);
        }
    };

    const applyResolvedControls = () => {
        if (view !== 'resolved') return;
        const filter = document.querySelector('[data-filter-input]')?.value.trim().toLowerCase() || '';
        const sort = document.querySelector('[data-sort-select]')?.value || 'created-desc';
        const sorted = [...currentIncidents].filter((incident) => {
            const text = [incident.description, incident.errorCode, incident.serviceName, incident.teamName]
                .filter(Boolean).join(' ').toLowerCase();
            return text.includes(filter);
        }).sort((a, b) => {
            const field = sort.startsWith('resolved') ? 'resolvedAt' : 'createdAt';
            const direction = sort.endsWith('asc') ? 1 : -1;
            return direction * ((dateValue(a[field])?.getTime() || 0) - (dateValue(b[field])?.getTime() || 0));
        });
        const container = document.querySelector('[data-incident-list]');
        if (!container) return;
        if (!sorted.length) {
            container.replaceChildren(element('div', 'empty-state', filter ? 'No incidents match your filter.' : 'No resolved incidents yet.'));
        } else {
            container.replaceChildren(...sorted.map((incident) => renderIncident(incident, 'RESOLVED')));
        }
    };

    const updateCountdowns = () => {
        document.querySelectorAll('[data-countdown]').forEach((container) => {
            const value = container.querySelector('.countdown-value');
            if (!value) return;
            const serverRemaining = Number(container.dataset.remainingSeconds || 0) * 1000;
            const elapsed = Date.now() - Number(container.dataset.startedAt || Date.now());
            const remaining = serverRemaining - elapsed;
            if (remaining <= 0) {
                value.textContent = 'Escalation due';
                container.classList.add('countdown-expired');
                return;
            }
            const totalSeconds = Math.floor(remaining / 1000);
            const hours = Math.floor(totalSeconds / 3600);
            const minutes = Math.floor((totalSeconds % 3600) / 60);
            const seconds = totalSeconds % 60;
            value.textContent = hours > 0
                ? `${hours}h ${String(minutes).padStart(2, '0')}m ${String(seconds).padStart(2, '0')}s`
                : `${minutes}m ${String(seconds).padStart(2, '0')}s`;
        });
    };

    const loadProfile = async () => {
        const container = document.querySelector('[data-profile-card]');
        if (!container) return;
        try {
            const profile = await api('/api/user/profile');
            const avatar = element('div', 'profile-avatar', `${profile.firstName?.[0] || ''}${profile.lastName?.[0] || ''}`.toUpperCase());
            const intro = element('div', 'profile-intro');
            intro.append(avatar, element('div', '', `${profile.firstName} ${profile.lastName}`), element('p', '', profile.teamName));
            const data = element('dl', 'profile-data');
            data.append(metadata('First name', profile.firstName), metadata('Last name', profile.lastName),
                metadata('Email address', profile.email), metadata('Team', profile.teamName));
            container.replaceChildren(intro, data);
        } catch (error) {
            setError(container, error, loadProfile);
        }
    };

    const handleAction = async (button) => {
        const card = button.closest('[data-incident-id]');
        const incidentId = card?.dataset.incidentId;
        if (!incidentId) return;
        const action = button.dataset.action;
        if (action === 'reject') {
            const dialog = document.querySelector('[data-reject-dialog]');
            if (dialog) {
                dialog.dataset.incidentId = incidentId;
                dialog.querySelector('textarea')?.focus();
                dialog.showModal();
            }
            return;
        }
        if (action === 'resolve' && !window.confirm('Resolve this incident? This will record the resolution in its history.')) return;
        button.disabled = true;
        try {
            await api(`/api/user/incidents/${encodeURIComponent(incidentId)}/${action}`, {method: 'POST'});
            showToast(action === 'acknowledge' ? 'Incident acknowledged.' : 'Incident resolved.');
            await loadIncidents();
        } catch (error) {
            showToast(error.message, true);
            button.disabled = false;
        }
    };

    document.addEventListener('click', (event) => {
        const button = event.target.closest('button[data-action]');
        if (button) handleAction(button);
    });

    document.querySelector('[data-confirm-reject]')?.addEventListener('click', async (event) => {
        const button = event.currentTarget;
        const dialog = document.querySelector('[data-reject-dialog]');
        const textarea = dialog?.querySelector('textarea');
        const reason = textarea?.value.trim();
        if (!dialog?.dataset.incidentId || !reason) {
            textarea?.setCustomValidity('Please provide a rejection reason.');
            textarea?.reportValidity();
            textarea?.addEventListener('input', () => textarea.setCustomValidity(''), {once: true});
            return;
        }
        button.disabled = true;
        try {
            await api(`/api/user/incidents/${encodeURIComponent(dialog.dataset.incidentId)}/reject`, {
                method: 'POST', body: JSON.stringify({reason})
            });
            dialog.close();
            textarea.value = '';
            showToast('Incident rejected and its next escalation level was notified.');
            await loadIncidents();
        } catch (error) {
            showToast(error.message, true);
        } finally {
            button.disabled = false;
        }
    });

    document.querySelector('[data-filter-input]')?.addEventListener('input', applyResolvedControls);
    document.querySelector('[data-sort-select]')?.addEventListener('change', applyResolvedControls);

    if (view === 'profile') loadProfile();
    else loadIncidents();

    window.setInterval(updateCountdowns, 1000);
    if (['active', 'incoming', 'dashboard'].includes(view)) {
        window.setInterval(() => loadIncidents(true), 30000);
    }
})();
