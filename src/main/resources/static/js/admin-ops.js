(() => {
  const page = document.body.dataset.page;
  const csrf = document.querySelector('meta[name="csrf-token"]')?.content;
  const csrfHeader = document.querySelector('meta[name="csrf-header"]')?.content || 'X-CSRF-TOKEN';
  const state = {incidentPage: 0, auditPage: 0, incidentSort: 'createdAt', direction: 'desc', incidents: []};
  const esc = (v) => String(v ?? '—').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const date = (v) => v ? new Date(v).toLocaleString() : '—';
  const duration = (n) => n == null ? '—' : (n < 60 ? `${Math.round(n)} min` : `${(n / 60).toFixed(1)} h`);
  const query = (values) => { const p = new URLSearchParams(); Object.entries(values).forEach(([k,v]) => { if (v !== '' && v != null) p.set(k,v); }); return p.toString(); };
  async function api(url, options={}) {
    const headers = new Headers(options.headers || {});
    if (options.body) headers.set('Content-Type','application/json');
    if (csrf && !['GET','HEAD'].includes((options.method || 'GET').toUpperCase())) headers.set(csrfHeader,csrf);
    const response = await fetch(url,{credentials:'same-origin',...options,headers});
    if (!response.ok) { let message=`Request failed (${response.status})`; try { const body=await response.json(); message=body.message || body.detail || body.error || message; } catch { try { message=(await response.text()) || message; } catch {} } throw new Error(message); }
    if (response.status===204) return null;
    const responseText=await response.text();
    return responseText ? JSON.parse(responseText) : null;
  }
  function showError(container, message) { if (container) container.innerHTML=`<tr><td colspan="12" class="empty-row error-text">${esc(message)}</td></tr>`; }
  function statusBadge(status) { return `<span class="status-badge status-${esc(String(status||'UNKNOWN').toLowerCase())}">${esc(status||'UNKNOWN')}</span>`; }
  function metric(label,value,note,klass='') { return `<article class="metric-card ${klass}"><div class="metric-label">${esc(label)}</div><div class="metric-value">${esc(value)}</div><div class="metric-note">${esc(note||'')}</div></article>`; }

  async function loadOverview() {
    const from=document.getElementById('date-from')?.value; const to=document.getElementById('date-to')?.value;
    try {
      const data=await api(`/api/admin/overview?${query({from,to})}`);
      const cards=[['Total incidents',data.totalIncidents,'In selected creation period','blue'],['Open incidents',data.openIncidents,'Require acknowledgement','red'],['Acknowledged',data.acknowledgedIncidents,'Being handled','amber'],['Resolved',data.resolvedIncidents,'Closed incidents','green'],['Unassigned',data.unassignedIncidents,'Active incidents without an owner','amber'],['Overdue',data.overdueIncidents,'Past escalation deadline','red'],['Total services',data.totalServices,'Registered services','blue'],['Healthy services',data.healthyServices,'Successful checks, no active incidents','green'],['Degraded services',data.degradedServices,'Responding with active incidents','amber'],['Unhealthy services',data.unhealthyServices,'Latest check failed','red'],['MTTA',duration(data.mttaMinutes),'Creation to first acknowledgement','blue'],['MTTR',duration(data.mttrMinutes),`${data.resolutionRate}% resolution rate`,'green']];
      document.getElementById('overview-kpis').innerHTML=cards.map(c=>metric(...c)).join('');
      renderTrend(document.getElementById('overview-trend'),data.trend?.[0]);
      const result=await api('/api/admin/incidents?page=0&size=10&sort=createdAt&direction=desc');
      document.getElementById('recent-incidents').innerHTML=result.content.length?result.content.map(i=>`<tr><td><a class="table-link mono" href="/admin/incidents/${esc(i.id)}">${esc(short(i.id))}</a></td><td>${esc(i.errorCode)}</td><td class="truncate">${esc(i.description)}</td><td>${esc(i.serviceName)}</td><td>${statusBadge(i.status)}</td><td>${esc(i.assignedUser)}</td><td>${esc(date(i.createdAt))}</td></tr>`).join(''):'<tr><td colspan="7" class="empty-row">No incidents for this period.</td></tr>';
    } catch(e) { document.getElementById('overview-kpis').innerHTML=`<div class="inline-error">${esc(e.message)}</div>`; }
  }
  function short(id) { return id ? String(id).slice(0,8) : '—'; }
  function renderTrend(el, trend) {
    if (!el) return;
    const created=trend?.created || [], resolved=trend?.resolved || [];
    const lookup=(list)=>new Map(list.map(x=>[new Date(x.bucket).getTime(),Number(x.total)]));
    const a=lookup(created),b=lookup(resolved),keys=[...new Set([...a.keys(),...b.keys()])].sort((x,y)=>x-y);
    if (!keys.length) { el.innerHTML='<div class="empty-state">No incident events in this date range.</div>'; return; }
    const max=Math.max(1,...keys.map(k=>Math.max(a.get(k)||0,b.get(k)||0)));
    el.innerHTML=`<div class="trend-legend"><span><i class="legend-created"></i> Created</span><span><i class="legend-resolved"></i> Resolved</span></div><div class="trend-bars">${keys.slice(-24).map(k=>`<div class="trend-column" title="${esc(new Date(k).toLocaleDateString())}: ${a.get(k)||0} created, ${b.get(k)||0} resolved"><div class="bar-pair"><i class="created-bar" style="height:${Math.max(2,(a.get(k)||0)/max*100)}%"></i><i class="resolved-bar" style="height:${Math.max(2,(b.get(k)||0)/max*100)}%"></i></div><span>${esc(new Date(k).toLocaleDateString(undefined,{month:'short',day:'numeric'}))}</span></div>`).join('')}</div>`;
  }

  function incidentParams() { return {q:document.getElementById('incident-q')?.value,status:document.getElementById('incident-status')?.value,serviceId:document.getElementById('incident-service')?.value,teamId:document.getElementById('incident-team')?.value,userId:document.getElementById('incident-user')?.value,level:document.getElementById('incident-level')?.value,from:document.getElementById('incident-from')?.value,to:document.getElementById('incident-to')?.value,assigned:document.getElementById('incident-assigned')?.value,overdue:document.getElementById('incident-overdue')?.value,page:state.incidentPage,size:20,sort:state.incidentSort,direction:state.direction}; }
  async function loadIncidents() {
    const rows=document.getElementById('incident-rows');
    try {
      const result=await api(`/api/admin/incidents?${query(incidentParams())}`); state.incidents=result.content;
      rows.innerHTML=result.content.length?result.content.map(i=>`<tr><td><a class="table-link mono" href="/admin/incidents/${esc(i.id)}">${esc(short(i.id))}</a></td><td>${esc(i.errorCode)}</td><td class="truncate">${esc(i.description)}</td><td>${esc(i.serviceName)}<small>${esc(i.teamName)}</small></td><td>${statusBadge(i.status)}${i.overdue?' <span class="status-badge status-open">OVERDUE</span>':''}</td><td>${esc(i.assignedUser)}</td><td>${esc(i.escalationLevel??'—')}</td><td>${esc(date(i.createdAt))}</td><td>${esc(date(i.updatedAt))}</td><td>${esc(date(i.nextEscalationAt))}</td></tr>`).join(''):'<tr><td colspan="10" class="empty-row">No incidents match the selected filters.</td></tr>';
      document.getElementById('incident-page-label').textContent=`Page ${result.number+1} of ${Math.max(1,result.totalPages)} · ${result.totalElements} incidents`;
      document.querySelector('[data-action="previous-page"]').disabled=result.first; document.querySelector('[data-action="next-page"]').disabled=result.last;
    } catch(e) { showError(rows,e.message); }
  }
  async function initIncidents() {
    try {
      const d=await api('/api/admin/configuration');
      document.getElementById('incident-service').insertAdjacentHTML('beforeend',d.services.map(s=>`<option value="${esc(s.id)}">${esc(s.name)}</option>`).join(''));
      document.getElementById('incident-team').insertAdjacentHTML('beforeend',d.teams.map(t=>`<option value="${esc(t.id)}">${esc(t.name)}</option>`).join(''));
      document.getElementById('incident-user').insertAdjacentHTML('beforeend',d.users.map(u=>`<option value="${esc(u.id)}">${esc(u.name)} · ${esc(u.team)}</option>`).join(''));
    } catch(e) { const rows=document.getElementById('incident-rows'); showError(rows,e.message); }
    await loadIncidents();
  }
  async function loadIncidentDetails() {
    const id=document.body.dataset.incidentId;
    try {
      const d=await api(`/api/admin/incidents/${encodeURIComponent(id)}`); const i=d.incident;
      document.getElementById('detail-title').textContent=`Incident ${short(i.id)} · ${i.errorCode}`;
      document.getElementById('detail-subtitle').textContent=`${i.serviceName} / ${i.teamName}`;
      document.getElementById('incident-summary').innerHTML=`<div class="panel-heading"><div><p class="eyebrow">INCIDENT INFORMATION</p><h2>${esc(i.errorCode)} ${statusBadge(i.status)}</h2></div></div><dl class="detail-list"><dt>ID</dt><dd class="mono">${esc(i.id)}</dd><dt>Description</dt><dd>${esc(i.description)}</dd><dt>Service</dt><dd>${esc(i.serviceName)}</dd><dt>Team</dt><dd>${esc(i.teamName)}</dd><dt>Assigned user</dt><dd>${esc(i.assignedUser)}</dd><dt>Escalation level</dt><dd>${esc(i.escalationLevel??'—')}</dd><dt>Created</dt><dd>${esc(date(i.createdAt))}</dd><dt>Last updated</dt><dd>${esc(date(i.updatedAt))}</dd><dt>Resolved</dt><dd>${esc(date(i.resolvedAt))}</dd><dt>Next escalation</dt><dd>${esc(date(i.nextEscalationAt))}</dd></dl>`;
      const select=document.getElementById('reassign-user'); select.innerHTML=d.eligibleUsers.map(u=>`<option value="${esc(u.id)}" ${u.id===i.assignedUserId?'selected':''}>${esc(u.firstName)} ${esc(u.lastName)} · ${esc(u.email)}</option>`).join('');
      document.getElementById('incident-alerts').innerHTML=d.alerts.length?`<div class="table-wrap"><table><thead><tr><th>Received</th><th>Error code</th><th>Message</th></tr></thead><tbody>${d.alerts.map(a=>`<tr><td>${esc(date(a.receivedAt))}</td><td>${esc(a.errorCode)}</td><td>${esc(a.message)}</td></tr>`).join('')}</tbody></table></div>`:'<div class="empty-state">No linked alerts.</div>';
      document.getElementById('incident-timeline').innerHTML=d.timeline.length?d.timeline.map(e=>`<li><span class="timeline-dot"></span><div><strong>${esc(e.eventType)}</strong><time>${esc(date(e.createdAt))}</time><p>${esc(e.description)}</p></div></li>`).join(''):'<li class="empty-state">No incident events recorded.</li>';
      const resolved=i.status==='RESOLVED'; document.querySelector('[data-action="reassign"]').disabled=resolved; document.querySelector('[data-action="escalate"]').disabled=resolved || i.status!=='OPEN';
    } catch(e) { document.getElementById('incident-summary').innerHTML=`<div class="inline-error">${esc(e.message)}</div>`; }
  }
  async function mutateIncident(action) {
    const id=document.body.dataset.incidentId;
    if(action==='reassign') { const userId=document.getElementById('reassign-user').value; if(!userId || !confirm('Confirm reassignment to the selected team member?')) return; await api(`/api/admin/incidents/${id}/reassign`,{method:'POST',body:JSON.stringify({userId})}); }
    if(action==='escalate') { if(!confirm('Trigger the next configured escalation level?')) return; await api(`/api/admin/incidents/${id}/escalate`,{method:'POST',body:'{}'}); }
    await loadIncidentDetails();
  }

  async function loadAnalytics() {
    const params=query({from:document.getElementById('date-from')?.value,to:document.getElementById('date-to')?.value});
    try {
      const [d,o]=await Promise.all([api(`/api/admin/analytics?${params}`),api(`/api/admin/overview?${params}`)]);
      document.getElementById('analytics-metrics').innerHTML=metric('Resolution rate',`${o.resolutionRate}%`,'Resolved / total created','green')+metric('Average MTTA',duration(o.mttaMinutes),'Creation to first ACK event','blue')+metric('Average MTTR',duration(o.mttrMinutes),'Creation to resolved timestamp','amber')+metric('Unassigned',o.unassignedIncidents,'Current active workload','red');
      renderTrend(document.getElementById('analytics-trend'),d.trend?.[0]);
      renderBars('analytics-status',(d.status||[]).map(x=>({label:x.status,total:x.total})));
      renderBars('analytics-services',d.byService||[]); renderBars('analytics-teams',d.byTeam||[]); renderBars('analytics-users',d.byUser||[]); renderBars('analytics-errors',d.errorCodes||[]);
      document.getElementById('analytics-repeated').innerHTML=d.repeated.length?d.repeated.map(x=>`<div class="data-row"><span>${esc(x.service)} · <b>${esc(x.error_code)}</b></span><strong>${esc(x.total)}</strong></div>`).join(''):'<div class="empty-state">No repeated service/error-code combinations.</div>';
      const groups=[['Teams · MTTA',d.mttaByTeam],['Teams · MTTR',d.mttrByTeam],['Users · MTTA',d.mttaByUser],['Users · MTTR',d.mttrByUser]];
      document.getElementById('analytics-times').innerHTML=groups.map(([title,list])=>`<h3>${esc(title)}</h3>${list.length?list.slice(0,8).map(x=>`<div class="data-row"><span>${esc(x.label)}</span><strong>${esc(duration(x.minutes))}</strong></div>`).join(''):'<p class="muted">No completed measurements.</p>'}`).join('');
    } catch(e) { document.getElementById('analytics-metrics').innerHTML=`<div class="inline-error">${esc(e.message)}</div>`; }
  }
  function renderBars(id,items) { const el=document.getElementById(id); if(!el)return; if(!items?.length){el.innerHTML='<div class="empty-state">No data for this date range.</div>';return;} const max=Math.max(1,...items.map(x=>Number(x.total)||0)); el.innerHTML=items.slice(0,12).map(x=>`<div class="bar-row"><span title="${esc(x.label)}">${esc(x.label)}</span><div class="bar-track"><i style="width:${(Number(x.total)||0)*100/max}%"></i></div><b>${esc(x.total)}</b></div>`).join(''); }

  async function loadHealth() {
    try {
      const list=await api('/api/admin/services');
      const counts={HEALTHY:0,DEGRADED:0,UNHEALTHY:0,INACTIVE:0,UNKNOWN:0}; list.forEach(s=>{let status=s.is_active?(s.last_health_status||'UNKNOWN'):'INACTIVE';counts[status]=(counts[status]||0)+1;});
      document.getElementById('health-summary').innerHTML=Object.entries(counts).map(([k,v])=>metric(k,v,'Current last-known state',k.toLowerCase())).join('');
      document.getElementById('service-health-rows').innerHTML=list.length?list.map(s=>`<tr><td><a class="table-link" href="/admin/services/${esc(s.id)}">${esc(s.name)}</a><small>${esc(s.description)}</small></td><td>${esc(s.team)}</td><td>${statusBadge(s.is_active?(s.last_health_status||'UNKNOWN'):'INACTIVE')}</td><td>${esc(s.active_incidents)}</td><td>${esc(date(s.last_health_check_at))}</td><td>${esc(date(s.last_successful_health_check_at))}</td><td>${s.health_response_time_ms==null?'—':`${esc(s.health_response_time_ms)} ms`}</td><td>${esc(s.last_health_error||'—')}</td><td><div class="row-actions"><button class="button secondary" data-check="${esc(s.id)}">Check now</button><input class="path-input" data-path="${esc(s.id)}" value="${esc(s.health_check_path||'/')}" aria-label="Health-check path"><button class="button secondary" data-save-path="${esc(s.id)}">Save path</button></div></td></tr>`).join(''):'<tr><td colspan="9" class="empty-row">No services are registered.</td></tr>';
    } catch(e) { showError(document.getElementById('service-health-rows'),e.message); }
  }
  async function runHealthCheck(id) { await api(`/api/admin/services/${id}/health-check`,{method:'POST',body:'{}'}); await loadHealth(); }
  async function saveHealthPath(id) { const value=document.querySelector(`[data-path="${CSS.escape(id)}"]`).value; await api(`/api/admin/services/${id}/health-check`,{method:'PUT',body:JSON.stringify({healthCheckPath:value})}); await loadHealth(); }
  async function loadServiceDetails() {
    const id=document.body.dataset.serviceId;
    try {
      const d=await api(`/api/admin/services/${id}`);
      document.getElementById('service-detail-title').textContent=d.name;
      document.getElementById('service-detail-subtitle').textContent=`${d.team} · ${d.active?'Active':'Inactive'}`;
      document.getElementById('service-detail-summary').innerHTML=`<div class="panel-heading"><div><p class="eyebrow">HEALTH SNAPSHOT</p><h2>${statusBadge(d.healthStatus)}</h2></div><a class="text-link" href="/admin/services-health">Configure health target →</a></div><dl class="detail-list"><dt>Description</dt><dd>${esc(d.description)}</dd><dt>Team</dt><dd>${esc(d.team)}</dd><dt>Health-check path</dt><dd class="mono">${esc(d.healthCheckPath)}</dd><dt>Last check</dt><dd>${esc(date(d.lastCheckAt))}</dd><dt>Last successful check</dt><dd>${esc(date(d.lastSuccessfulCheckAt))}</dd><dt>Response time</dt><dd>${d.responseTimeMs==null?'—':`${esc(d.responseTimeMs)} ms`}</dd><dt>Last result</dt><dd>${esc(d.lastError||'Successful response')}</dd></dl>`;
      document.getElementById('service-active-incidents').innerHTML=d.activeIncidents.length?d.activeIncidents.map(i=>`<tr><td><a class="table-link" href="/admin/incidents/${esc(i.id)}">${esc(short(i.id))}</a></td><td>${esc(i.error_code)}</td><td class="truncate">${esc(i.description)}</td><td>${statusBadge(i.status)}</td><td>${esc(date(i.created_at))}</td><td class="mono">${esc(i.assigned_user_id)}</td></tr>`).join(''):'<tr><td colspan="6" class="empty-row">No active incidents for this service.</td></tr>';
      document.getElementById('service-recent-incidents').innerHTML=d.recentIncidents.length?d.recentIncidents.map(i=>`<tr><td><a class="table-link" href="/admin/incidents/${esc(i.id)}">${esc(short(i.id))}</a></td><td>${esc(i.error_code)}</td><td>${statusBadge(i.status)}</td><td>${esc(date(i.created_at))}</td><td>${esc(date(i.resolved_at))}</td></tr>`).join(''):'<tr><td colspan="5" class="empty-row">No incidents have been recorded for this service.</td></tr>';
    } catch(e) { document.getElementById('service-detail-summary').innerHTML=`<div class="inline-error">${esc(e.message)}</div>`; }
  }

  async function loadTeams() {
    try {
      const [teams,users]=await Promise.all([api('/api/admin/teams/performance'),api('/api/admin/users/performance')]);
      document.getElementById('team-rows').innerHTML=teams.length?teams.map(t=>`<tr><td><button class="table-link" data-team="${esc(t.id)}">${esc(t.name)}</button></td><td>${esc(t.total_incidents)}</td><td>${esc(t.open_incidents)}</td><td>${esc(t.acknowledged_incidents)}</td><td>${esc(t.resolved_incidents)}</td><td>${esc(t.unassigned_incidents)}</td><td>${esc(t.active_users)}</td><td>${esc(duration(t.mtta_minutes))}</td><td>${esc(duration(t.mttr_minutes))}</td><td>${t.total_incidents?`${(100*t.resolved_incidents/t.total_incidents).toFixed(1)}%`:'—'}</td></tr>`).join(''):'<tr><td colspan="10" class="empty-row">No team data.</td></tr>';
      document.getElementById('user-performance-rows').innerHTML=users.length?users.map(u=>{const load=Number(u.active_workload)||0;const level=load>=5?'High':load>=3?'Elevated':'Within current range';return `<tr><td>${esc(u.first_name)} ${esc(u.last_name)}</td><td>${esc(u.team)}</td><td>${esc(u.total_assigned)}</td><td>${esc(u.incoming)}</td><td>${esc(u.acknowledged)}</td><td>${esc(u.resolved)}</td><td><span class="load-indicator load-${load>=5?'high':load>=3?'medium':'low'}">${load} · ${level}</span></td><td>${esc(duration(u.mtta_minutes))}</td><td>${esc(duration(u.mttr_minutes))}</td><td><div class="load-track"><i style="width:${Math.min(100,load*12)}%"></i></div></td></tr>`;}).join(''):'<tr><td colspan="10" class="empty-row">No user workload data.</td></tr>';
    } catch(e) { showError(document.getElementById('team-rows'),e.message); }
  }
  async function loadTeamDetails(id) { const d=await api(`/api/admin/teams/${id}`),m=d.metrics; const el=document.getElementById('team-detail'); el.classList.remove('hidden'); el.innerHTML=`<div class="panel-heading"><div><p class="eyebrow">TEAM DETAILS</p><h2>${esc(d.name)}</h2></div></div><div class="kpi-grid">${metric('Total incidents',m.total_incidents,'Across team services','blue')}${metric('Active workload',m.active_workload,'Open and acknowledged','amber')}${metric('Resolved',m.resolved_incidents,'Resolved incidents','green')}${metric('Resolution rate',`${Number(m.resolution_rate||0).toFixed(1)}%`,'Resolved / all team incidents','blue')}${metric('Average MTTA',duration(m.mtta_minutes),'Creation to first acknowledgement','amber')}${metric('Average MTTR',duration(m.mttr_minutes),'Creation to resolution','green')}</div><h3>Members</h3><div class="data-list">${d.members.map(m=>`<div class="data-row"><span>${esc(m.name)} · ${esc(m.email)}</span><strong>${esc(m.role)}</strong></div>`).join('')||'<p>No team members.</p>'}</div><h3>Recent team incidents (up to 100)</h3><div class="table-wrap"><table><thead><tr><th>ID</th><th>Error code</th><th>Status</th><th>Created</th><th>Resolved</th><th>Assigned</th></tr></thead><tbody>${d.incidents.map(i=>`<tr><td><a class="table-link" href="/admin/incidents/${esc(i.id)}">${esc(short(i.id))}</a></td><td>${esc(i.error_code)}</td><td>${statusBadge(i.status)}</td><td>${esc(date(i.created_at))}</td><td>${esc(date(i.resolved_at))}</td><td>${esc(i.assigned_user)}</td></tr>`).join('')}</tbody></table></div>`; }

  async function loadAudit() {
    const p=query({actor:document.getElementById('audit-actor')?.value,action:document.getElementById('audit-action')?.value,entityType:document.getElementById('audit-entity')?.value,q:document.getElementById('audit-q')?.value,from:document.getElementById('audit-from')?.value,to:document.getElementById('audit-to')?.value,page:state.auditPage,size:50});
    try { const r=await api(`/api/admin/audit?${p}`); const rows=document.getElementById('audit-rows'); rows.innerHTML=r.content.length?r.content.map(e=>`<tr><td>${esc(date(e.createdAt))}</td><td>${esc(e.actorEmail)}</td><td><code>${esc(e.actionType)}</code></td><td>${esc(e.entityType)}<small>${esc(e.entityId)}</small></td><td>${esc(e.description)}</td><td class="truncate">${esc(e.safeMetadata||'—')}</td></tr>`).join(''):'<tr><td colspan="6" class="empty-row">No audit entries match these filters.</td></tr>'; document.getElementById('audit-page-label').textContent=`Page ${r.number+1} of ${Math.max(r.totalPages,1)} · ${r.totalElements} events`; document.querySelector('[data-action="audit-prev"]').disabled=r.first;document.querySelector('[data-action="audit-next"]').disabled=r.last; }
    catch(e){showError(document.getElementById('audit-rows'),e.message);}
  }

  async function loadConfiguration() {
    try {
      const d=await api('/api/admin/configuration');
      const teamOptions=d.teams.map(t=>`<option value="${esc(t.id)}">${esc(t.name)}</option>`).join('');
      const teamRows=document.getElementById('config-team-rows'); if(teamRows) teamRows.innerHTML=d.teams.map(t=>`<tr><td>${esc(t.name)}</td><td class="mono">${esc(t.id)}</td><td><button class="button secondary" data-edit-team="${esc(t.id)}" data-name="${esc(t.name)}">Rename</button><button class="button danger" data-delete-team="${esc(t.id)}">Delete team</button></td></tr>`).join('')||'<tr><td colspan="3" class="empty-row">No teams are configured.</td></tr>';
      const serviceTeamSelect=document.getElementById('service-team-options'); if(serviceTeamSelect) serviceTeamSelect.innerHTML='<option value="">Choose a team</option>'+teamOptions;
      const userTeamSelect=document.getElementById('user-team-options'); if(userTeamSelect) userTeamSelect.innerHTML='<option value="">Choose a team</option>'+teamOptions;
      const serviceRows=document.getElementById('config-service-rows'); if(serviceRows) serviceRows.innerHTML=d.services.map(s=>`<tr><td><a class="table-link" href="/admin/services/${esc(s.id)}">${esc(s.name)}</a></td><td>${esc(s.team)}</td><td>${s.active?'Active':'Inactive'}</td><td>${s.has_health_url?'Configured':'Not configured'}</td><td><button class="button secondary" data-configure-service="${esc(s.id)}" data-url="${esc(s.safe_health_url)}" data-path="${esc(s.health_check_path||'/')}">Configure health target</button><button class="button secondary" data-service-active="${esc(s.id)}" data-active="${s.active}">${s.active?'Deactivate':'Activate'}</button><button class="button danger" data-delete-service="${esc(s.id)}">Delete</button></td></tr>`).join('')||'<tr><td colspan="5" class="empty-row">No services are configured.</td></tr>';
      const userRows=document.getElementById('config-user-rows'); if(userRows) userRows.innerHTML=d.users.map(u=>`<tr><td>${esc(u.name)}</td><td>${esc(u.email)}</td><td>${esc(u.team)}</td><td>${esc(u.role)}</td><td><div class="row-actions"><button class="button secondary" data-role-user="${esc(u.id)}" data-role="${esc(u.role)}">Change role</button><button class="button secondary" data-reset-user="${esc(u.id)}">Reset password</button><button class="button danger" data-delete-user="${esc(u.id)}">Delete</button></div></td></tr>`).join('')||'<tr><td colspan="5" class="empty-row">No users are configured.</td></tr>';
    } catch(e) { message(e.message,true); }
  }
  function message(text,error=false) { const el=document.getElementById('action-message'); if(el){el.textContent=text;el.className=`action-message ${error?'error-text':'success-text'}`;} }
  async function submitForm(form,endpoint,method='POST') {
    const body=Object.fromEntries(new FormData(form));
    if(form.querySelector('[name="active"]'))body.active=!!form.querySelector('[name="active"]').checked;
    if(body.password==='')delete body.password;
    if(body.escalationTimeoutMinutes==='')delete body.escalationTimeoutMinutes;
    if(body.escalationTimeoutMinutes!==undefined)body.escalationTimeoutMinutes=Number(body.escalationTimeoutMinutes);
    const result=await api(endpoint,{method,body:JSON.stringify(body)});
    const success=form.id==='create-user-form'
      ? (result?.escalationLevel?`User created successfully. Escalation Level ${result.escalationLevel} assigned.`:'User created successfully.')
      : 'Saved successfully.';
    message(success);
    form.reset();
    await loadConfiguration();
  }
  async function loadServiceActivation(id,active) { const response=await api(`/api/admin/services/${id}/active`,{method:'PATCH',body:JSON.stringify({active})}); await loadConfiguration(); }

  document.addEventListener('click',async e=>{
    const action=e.target.closest('[data-action]')?.dataset.action;
    try {
      if(action==='apply-range'){const p=document.getElementById('period').value;const now=new Date();let from=null;if(p==='today')from=now;else if(p!=='all')from=new Date(now.getTime()-Number(p)*86400000);document.getElementById('date-from').value=from?from.toISOString().slice(0,10):'';document.getElementById('date-to').value=p==='all'?'':now.toISOString().slice(0,10);await loadOverview();}
      if(action==='search-incidents'){state.incidentPage=0;await loadIncidents();}
      if(action==='previous-page'){state.incidentPage=Math.max(0,state.incidentPage-1);await loadIncidents();}
      if(action==='next-page'){state.incidentPage++;await loadIncidents();}
      if(action==='reassign'||action==='escalate') await mutateIncident(action);
      if(action==='apply-analytics') await loadAnalytics();
      if(action==='reload-health') await loadHealth();
      if(action==='service-check'){await api(`/api/admin/services/${document.body.dataset.serviceId}/health-check`,{method:'POST',body:'{}'});alert('Health check queued. Refresh the health page shortly.');}
      if(action==='search-audit'){state.auditPage=0;await loadAudit();}
      if(action==='audit-prev'){state.auditPage=Math.max(0,state.auditPage-1);await loadAudit();}
      if(action==='audit-next'){state.auditPage++;await loadAudit();}
      const check=e.target.closest('[data-check]');if(check)await runHealthCheck(check.dataset.check);
      const save=e.target.closest('[data-save-path]');if(save)await saveHealthPath(save.dataset.savePath);
      const team=e.target.closest('[data-team]');if(team)await loadTeamDetails(team.dataset.team);
      const delService=e.target.closest('[data-delete-service]');if(delService&&confirm('Delete this service? Existing incidents may prevent removal.')){await api(`/api/admin/services/${delService.dataset.deleteService}`,{method:'DELETE'});await loadConfiguration();}
      const active=e.target.closest('[data-service-active]');if(active){await loadServiceActivation(active.dataset.serviceActive,active.dataset.active!=='true');}
      const configure=e.target.closest('[data-configure-service]');if(configure){const baseUrl=prompt('Public HTTP or HTTPS service URL (leave empty to disable checks)',configure.dataset.url);if(baseUrl!==null){const path=prompt('Health-check path',configure.dataset.path||'/');if(path!==null){await api(`/api/admin/services/${configure.dataset.configureService}/health-target`,{method:'PUT',body:JSON.stringify({baseUrl,healthCheckPath:path})});await loadConfiguration();}}}
      const delUser=e.target.closest('[data-delete-user]');if(delUser&&confirm('Delete this user? This action is audited.')){await api(`/api/admin/users/${delUser.dataset.deleteUser}`,{method:'DELETE'});await loadConfiguration();}
      const delTeam=e.target.closest('[data-delete-team]');if(delTeam&&confirm('Delete this team? Teams with users or services cannot be deleted.')){await api(`/api/admin/teams/${delTeam.dataset.deleteTeam}`,{method:'DELETE'});await loadConfiguration();}
      const editTeam=e.target.closest('[data-edit-team]');if(editTeam){const name=prompt('New team name',editTeam.dataset.name);if(name&&name.trim()){await api(`/api/admin/teams/${editTeam.dataset.editTeam}`,{method:'PUT',body:JSON.stringify({name:name.trim()})});await loadConfiguration();}}
      const role=e.target.closest('[data-role-user]');if(role){const newRole=role.dataset.role==='ADMIN'?'USER':'ADMIN';if(confirm(`Change this user's role to ${newRole}?`)){await api(`/api/admin/users/${role.dataset.roleUser}/role`,{method:'PATCH',body:JSON.stringify({role:newRole})});await loadConfiguration();}}
      const reset=e.target.closest('[data-reset-user]');if(reset){const password=prompt('Enter a new password (12–72 characters).');if(password){await api(`/api/admin/users/${reset.dataset.resetUser}/password`,{method:'PATCH',body:JSON.stringify({password})});message('Password reset. The password was not added to the audit log.');}}
    } catch(err) { message(err.message,true); }
  });
  document.addEventListener('submit',async e=>{e.preventDefault();try{if(e.target.id==='create-team-form')await submitForm(e.target,'/api/admin/teams');if(e.target.id==='create-service-form')await submitForm(e.target,'/api/admin/services');if(e.target.id==='create-user-form')await submitForm(e.target,'/api/admin/users');}catch(err){message(err.message,true);}});
  document.addEventListener('click',e=>{const sort=e.target.closest('[data-sort]');if(sort){state.incidentSort=sort.dataset.sort;state.direction=state.direction==='asc'?'desc':'asc';state.incidentPage=0;loadIncidents();}});

  if(page==='overview') { const to=new Date();const from=new Date(to.getTime()-7*86400000);document.getElementById('date-from').value=from.toISOString().slice(0,10);document.getElementById('date-to').value=to.toISOString().slice(0,10);loadOverview(); }
  if(page==='incidents') initIncidents();
  if(page==='incident-detail') loadIncidentDetails();
  if(page==='analytics') loadAnalytics();
  if(page==='health') loadHealth();
  if(page==='service-detail') loadServiceDetails();
  if(page==='teams') loadTeams();
  if(page==='audit') loadAudit();
  if(page==='config-services'||page==='config-users') loadConfiguration();
})();
