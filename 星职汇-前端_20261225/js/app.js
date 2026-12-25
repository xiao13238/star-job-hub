/* 星职汇纯静态前端：原生 JS + hash 路由，对接 Spring Boot 接口 */
(function () {
    'use strict';

    // ---------- 基础工具 ----------
    var TOKEN_KEY = 'starjob_token';
    var USER_KEY = 'starjob_user';
    // 管理端 LangGraph AI 审核助手（独立 Python 服务）
    var AI_AGENT_BASE = 'http://127.0.0.1:8001';

    function getToken() { return localStorage.getItem(TOKEN_KEY) || ''; }
    function getUser() {
        try { return JSON.parse(localStorage.getItem(USER_KEY) || 'null'); }
        catch (e) { return null; }
    }
    function setAuth(token, user) {
        localStorage.setItem(TOKEN_KEY, token);
        localStorage.setItem(USER_KEY, JSON.stringify(user));
    }
    function clearAuth() {
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(USER_KEY);
    }

    function esc(s) {
        if (s === null || s === undefined) return '';
        return String(s).replace(/[&<>"']/g, function (c) {
            return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
        });
    }

    function fmtTime(t) {
        if (!t) return '—';
        if (typeof t === 'string') return t.replace('T', ' ').substring(0, 16);
        return String(t);
    }

    function salaryText(j) {
        if (j.salaryMin == null && j.salaryMax == null) return '薪资面议';
        if (j.salaryMin != null && j.salaryMax != null) return j.salaryMin + '-' + j.salaryMax + ' 元/时';
        return (j.salaryMin || j.salaryMax) + ' 元/时起';
    }

    var ICON = {
        loc: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 10c0 7-9 12-9 12s-9-5-9-12a9 9 0 0 1 18 0z"/><circle cx="12" cy="10" r="3"/></svg>',
        time: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>',
        deadline: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4M8 2v4M3 10h18"/></svg>',
        check: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"/></svg>',
        shield: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg>',
        pin: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 10c0 7-9 12-9 12s-9-5-9-12a9 9 0 0 1 18 0z"/><circle cx="12" cy="10" r="3"/></svg>',
        star: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 2.5l2.86 6.02 6.64.78-4.92 4.55 1.32 6.55L12 17.18 6.1 20.4l1.32-6.55L2.5 9.3l6.64-.78z"/></svg>'
    };

    var TYPE_LABEL = { ON_CAMPUS: '校内', OFF_CAMPUS: '校外' };
    var JOB_STATUS = {
        PENDING: '待审核', ONLINE: '招聘中', REJECTED: '已驳回',
        OFFLINE: '已下架', EXPIRED: '已截止'
    };
    var APP_STATUS = {
        PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回',
        CANCELED: '已取消', EXPIRED: '已截止'
    };

    function typeBadge(t) {
        var cls = t === 'ON_CAMPUS' ? 'campus' : 'offcampus';
        return '<span class="badge ' + cls + '">' + (TYPE_LABEL[t] || t) + '</span>';
    }
    function statusBadge(map, s) {
        var cls = (s || '').toLowerCase();
        return '<span class="badge ' + cls + '">' + ((map && map[s]) || s || '') + '</span>';
    }

    var toastTimer = null;
    function toast(msg, isError) {
        var el = document.getElementById('toast');
        el.textContent = msg;
        el.className = 'toast' + (isError ? ' error' : '');
        clearTimeout(toastTimer);
        toastTimer = setTimeout(function () { el.className = 'toast hidden'; }, 2600);
    }

    function qs(params) {
        var parts = [];
        Object.keys(params || {}).forEach(function (k) {
            var v = params[k];
            if (v !== null && v !== undefined && v !== '') {
                parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(v));
            }
        });
        return parts.length ? '?' + parts.join('&') : '';
    }

    function request(path, options) {
        options = options || {};
        var headers = { 'Content-Type': 'application/json' };
        if (getToken()) headers.Authorization = 'Bearer ' + getToken();
        return fetch(path, {
            method: options.method || 'GET',
            headers: headers,
            body: options.body ? JSON.stringify(options.body) : undefined
        }).then(function (resp) {
            return resp.json().catch(function () { return {}; }).then(function (data) {
                if (resp.status === 401) {
                    clearAuth();
                    location.hash = '#/login';
                    throw new Error(data.message || '登录已过期，请重新登录');
                }
                if (!resp.ok || (data.code && data.code !== 200)) {
                    throw new Error(data.message || '请求失败（' + resp.status + '）');
                }
                return data.data;
            });
        });
    }

    // ---------- 导航 ----------
    var NAVS = {
        STUDENT: [
            ['#/home', '首页推荐'],
            ['#/jobs', '找岗位'],
            ['#/profile', '求职意向'],
            ['#/applications', '我的报名'],
            ['#/assistant', '智能助手'],
            ['#/notifications', '通知']
        ],
        ENTERPRISE: [
            ['#/ent/jobs', '岗位管理'],
            ['#/ent/review', '报名审核'],
            ['#/assistant', '智能助手'],
            ['#/notifications', '通知']
        ],
        ADMIN: [
            ['#/admin', '数据概览'],
            ['#/admin/jobs', '岗位审核'],
            ['#/admin/enterprises', '企业核验'],
            ['#/admin/reports', '举报处理'],
            ['#/admin/announcements', '安全公告'],
            ['#/admin/keywords', '风险关键词']
        ]
    };

    function defaultHash(role) {
        if (role === 'ENTERPRISE') return '#/ent/jobs';
        if (role === 'ADMIN') return '#/admin';
        return '#/home';
    }

    var NAV_PATHS = {
        '#/home': '<path d="M3 10.5L12 3l9 7.5"/><path d="M5 9.5V21h14V9.5"/><path d="M9.5 21v-6h5v6"/>',
        '#/jobs': '<rect x="3" y="7" width="18" height="13" rx="2"/><path d="M8 7V5a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/>',
        '#/profile': '<circle cx="12" cy="8" r="4"/><path d="M4 21c0-4 3.6-6.5 8-6.5s8 2.5 8 6.5"/>',
        '#/applications': '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><path d="M9 15l2 2 4-4"/>',
        '#/assistant': '<path d="M21 11.5a8.38 8.38 0 0 1-8.5 8.5 8.5 8.5 0 0 1-3.8-.9L3 21l1.9-5.7A8.38 8.38 0 0 1 4 11.5 8.5 8.5 0 0 1 12.5 3 8.38 8.38 0 0 1 21 11.5z"/>',
        '#/notifications': '<path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.7 21a2 2 0 0 1-3.4 0"/>',
        '#/ent/jobs': '<rect x="2" y="7" width="20" height="14" rx="2"/><path d="M16 21V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16"/>',
        '#/ent/review': '<path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M16 11l2 2 4-4"/>',
        '#/admin': '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/><path d="M9 12l2 2 4-4"/>',
        '#/admin/jobs': '<path d="M9 11l3 3L22 4"/><path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11"/>',
        '#/admin/enterprises': '<path d="M3 21h18"/><path d="M5 21V7l7-4 7 4v14"/><path d="M9 9h.01M9 13h.01M9 17h.01M15 9h.01M15 13h.01M15 17h.01"/>',
        '#/admin/reports': '<path d="M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z"/><path d="M4 22v-7"/>',
        '#/admin/announcements': '<path d="M3 11l18-5v12L3 14v-3z"/><path d="M11.6 16.8a3 3 0 1 1-5.8-1.6"/>',
        '#/admin/keywords': '<path d="M20.59 13.41L12 22l-9-9V3h10l7.59 7.59a2 2 0 0 1 0 2.82z"/><circle cx="7.5" cy="7.5" r="1.2" fill="currentColor"/>'
    };

    function navIcon(hash) {
        var p = NAV_PATHS[hash] || NAV_PATHS['#/home'];
        return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' + p + '</svg>';
    }

    function renderTopbar() {
        var u = getUser();
        var bar = document.getElementById('topbar');
        if (!u) { bar.classList.add('hidden'); return; }
        bar.classList.remove('hidden');
        document.body.classList.remove('no-side');
        document.getElementById('userLabel').textContent =
            (u.realName || u.username) + ' · ' + ({ STUDENT: '学生', ENTERPRISE: '企业', ADMIN: '管理员' }[u.role] || u.role);
        var av = document.getElementById('userAvatar');
        if (av) av.textContent = (u.realName || u.username || '?').trim().charAt(0);
        var nav = document.getElementById('nav');
        nav.innerHTML = (NAVS[u.role] || []).map(function (n) {
            return '<a data-href="' + n[0] + '" title="' + n[1] + '">' +
                '<span class="nav-ico">' + navIcon(n[0]) + '</span>' +
                '<span class="nav-txt">' + n[1] + '</span></a>';
        }).join('');
        Array.prototype.forEach.call(nav.querySelectorAll('a'), function (a) {
            a.onclick = function () { location.hash = a.getAttribute('data-href'); };
        });
        document.querySelector('.brand').onclick = function () { location.hash = defaultHash(u.role); };
        highlightNav();
        syncTopbarShadow();
    }

    function highlightNav() {
        var hash = location.hash || '';
        document.querySelectorAll('#nav a').forEach(function (a) {
            var h = a.getAttribute('data-href');
            var active = hash === h || hash.indexOf(h + '/') === 0 ||
                (h === '#/home' && (hash === '#/' || hash === ''));
            a.classList.toggle('active', active);
        });
    }

    document.getElementById('logoutBtn').onclick = function () {
        clearAuth();
        location.hash = '#/login';
        render();
    };

    function syncTopbarShadow() {
        var bar = document.getElementById('topbar');
        if (bar && !bar.classList.contains('hidden')) {
            bar.classList.toggle('scrolled', window.scrollY > 8);
        }
    }
    window.addEventListener('scroll', syncTopbarShadow, { passive: true });

    // ---------- 复用片段 ----------
    // 企业认证徽标（学生端信任展示）
    function entVerifyBadge(j) {
        return j.enterpriseVerifyStatus === 'APPROVED'
            ? '<span class="badge ent-verified">✓ 企业已认证</span>' : '';
    }
    // 企业违规记录徽标
    function entRiskBadge(j) {
        return (Number(j.enterpriseViolationCount || 0) > 0)
            ? '<span class="badge ent-risk">违规 ' + Number(j.enterpriseViolationCount) + ' 次</span>' : '';
    }
    // 学生侧报名热度：X 人报名 · Y 人已录用
    function applyHeatLine(j) {
        return '<div class="apply-heat">' +
            '<span class="heat-pill"><b>' + Number(j.applyCount || 0) + '</b> 人报名</span>' +
            '<span class="heat-pill ok"><b>' + Number(j.approvedCount || 0) + '</b> 人已录用</span>' +
        '</div>';
    }
    // 企业侧岗位报名统计条
    function entStatBar(j) {
        var pending = Number(j.pendingCount || 0);
        return '<div class="ent-stat-bar">' +
            '<span class="ent-stat"><b>' + Number(j.applyCount || 0) + '</b> 报名</span>' +
            '<span class="ent-stat pending' + (pending > 0 ? ' has' : '') + '"><b>' + pending + '</b> 待审核</span>' +
            '<span class="ent-stat approved"><b>' + Number(j.approvedCount || 0) + '</b> 已录用</span>' +
            (pending > 0 ? '<button class="btn btn-sm ent-goreview" type="button">去审核</button>' : '') +
        '</div>';
    }

    function jobCard(j, extra) {
        return '<div class="job-card" data-job="' + j.id + '">' +
            '<div class="job-head">' +
                '<div class="job-title">' + esc(j.title) + '</div>' +
                '<div class="job-salary">' + salaryText(j) + '</div>' +
            '</div>' +
            '<div class="badges">' +
                typeBadge(j.jobType) +
                statusBadge(JOB_STATUS, j.status) +
                (j.suspicious === 1 ? '<span class="badge suspicious">信息待核实</span>' : '') +
                entVerifyBadge(j) +
                entRiskBadge(j) +
                (extra || '') +
            '</div>' +
            '<div class="job-meta">' +
                '<span class="meta-item">' + ICON.loc + esc(j.location || '—') + '</span>' +
                '<span class="meta-item">' + ICON.time + esc(j.workTime || '时间面议') + '</span>' +
                '<span class="meta-item">' + ICON.deadline + '截止 ' + fmtTime(j.deadline) + '</span>' +
            '</div>' +
            '<div class="job-ent-line">' +
                '<span class="ent-name">' + esc(j.enterpriseName || '发布企业') + '</span>' +
                applyHeatLine(j) +
            '</div>' +
            (j.description ? '<div class="job-desc">' + esc(j.description) + '</div>' : '') +
        '</div>';
    }

    function bindJobCards(root) {
        root.querySelectorAll('[data-job]').forEach(function (el) {
            el.onclick = function () { location.hash = '#/job/' + el.getAttribute('data-job'); };
        });
    }

    var EMPTY_SVG =
        '<svg viewBox="0 0 64 64" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">' +
        '<path d="M16 27h32l-3.2 17.2A4 4 0 0 1 40.86 47H23.14a4 4 0 0 1-3.94-2.8L16 27z"/>' +
        '<path d="M24 27a8 8 0 0 1 16 0"/>' +
        '<path d="M26 35h12"/></svg>';

    function emptyBox(text, actionHtml) {
        return '<div class="empty-state">' +
            '<div class="empty-illu">' + EMPTY_SVG + '</div>' +
            '<div class="empty-text">' + esc(text) + '</div>' +
            (actionHtml ? '<div class="empty-action">' + actionHtml + '</div>' : '') +
        '</div>';
    }

    function skJobCards(n) {
        var s = '';
        for (var i = 0; i < (n || 6); i++) {
            s += '<div class="sk-card">' +
                '<div class="sk sk-title"></div>' +
                '<div class="sk-badges"><span class="sk sk-badge"></span><span class="sk sk-badge" style="width:66px"></span></div>' +
                '<div class="sk sk-line w90"></div>' +
                '<div class="sk sk-line w70"></div>' +
                '<div class="sk sk-line w40" style="margin-bottom:0"></div>' +
            '</div>';
        }
        return s;
    }
    function skeletonJobGrid(n) { return '<div class="sk-grid">' + skJobCards(n) + '</div>'; }
    function skRows(n) {
        var s = '';
        for (var i = 0; i < (n || 4); i++) {
            s += '<div class="sk-card">' +
                '<div class="sk sk-title" style="width:42%"></div>' +
                '<div class="sk sk-line w90"></div>' +
                '<div class="sk sk-line w60"></div>' +
                '<div class="sk sk-line w40" style="margin-bottom:0"></div>' +
            '</div>';
        }
        return s;
    }

    // ---------- 登录 / 注册 ----------
    function viewLogin(app) {
        document.getElementById('topbar').classList.add('hidden');
        var mode = 'login';
        app.innerHTML =
            '<div class="auth-wrap auth-campus">' +
                '<div class="auth-card">' +
                    '<div class="auth-logo"><span class="brand-mark lg">' + ICON.star.replace('currentColor', '#fff') + '</span><span>星职汇</span></div>' +
                    '<h1 class="auth-title" id="authTitle">欢迎回来</h1>' +
                    '<p class="auth-sub" id="authSub">登录后查看推荐岗位、报名进度与安全助手</p>' +
                    '<div class="auth-tabs">' +
                        '<button id="tabLogin" class="active">登录</button>' +
                        '<button id="tabReg">注册</button>' +
                    '</div>' +
                    '<div id="formArea"></div>' +
                    '<div class="auth-tip">管理员 admin / admin123456　学生 stu1 / 123456</div>' +
                '</div>' +
            '</div>';

        function loginForm() {
            var tt = document.getElementById('authTitle');
            var ss = document.getElementById('authSub');
            if (tt) tt.textContent = '欢迎回来';
            if (ss) ss.textContent = '登录后查看推荐岗位、报名进度与安全助手';
            document.getElementById('formArea').innerHTML =
                '<div class="form-item"><label>账号</label><input id="fUser" placeholder="请输入账号"></div>' +
                '<div class="form-item"><label>密码</label><input id="fPwd" type="password" placeholder="请输入密码"></div>' +
                '<button class="btn btn-block" id="submitBtn">登 录</button>';
            document.getElementById('submitBtn').onclick = doLogin;
            document.getElementById('fPwd').onkeydown = function (e) { if (e.key === 'Enter') doLogin(); };
        }

        function regForm() {
            var tt = document.getElementById('authTitle');
            var ss = document.getElementById('authSub');
            if (tt) tt.textContent = '创建账号';
            if (ss) ss.textContent = '注册学生或企业账号，开启校园兼职之旅';
            document.getElementById('formArea').innerHTML =
                '<div class="form-item"><label>账号</label><input id="rUser"></div>' +
                '<div class="form-item"><label>密码</label><input id="rPwd" type="password"></div>' +
                '<div class="form-item"><label>真实姓名 / 联系人</label><input id="rName"></div>' +
                '<div class="form-item"><label>手机号</label><input id="rPhone"></div>' +
                '<div class="form-item"><label>角色</label>' +
                    '<select id="rRole"><option value="STUDENT">学生</option>' +
                    '<option value="ENTERPRISE">企业 / 商家</option></select></div>' +
                '<div class="form-item hidden" id="entNameItem"><label>企业名称</label><input id="rEntName"></div>' +
                '<button class="btn btn-block" id="submitBtn">注 册</button>';
            document.getElementById('rRole').onchange = function () {
                document.getElementById('entNameItem').classList.toggle('hidden', this.value !== 'ENTERPRISE');
            };
            document.getElementById('submitBtn').onclick = doRegister;
        }

        function doLogin() {
            var username = document.getElementById('fUser').value.trim();
            var password = document.getElementById('fPwd').value;
            if (!username || !password) return toast('请输入账号和密码', true);
            request('/auth/login', { method: 'POST', body: { username: username, password: password } })
                .then(function (d) {
                    setAuth(d.token, {
                        userId: d.userId, role: d.role,
                        username: d.username, realName: d.realName
                    });
                    toast('登录成功');
                    location.hash = defaultHash(d.role);
                    render();
                }).catch(function (e) { toast(e.message, true); });
        }

        function doRegister() {
            var role = document.getElementById('rRole').value;
            var body = {
                username: document.getElementById('rUser').value.trim(),
                password: document.getElementById('rPwd').value,
                realName: document.getElementById('rName').value.trim(),
                phone: document.getElementById('rPhone').value.trim(),
                role: role
            };
            if (role === 'ENTERPRISE') body.enterpriseName = document.getElementById('rEntName').value.trim();
            if (!body.username || !body.password || !body.realName) return toast('请填写必填信息', true);
            request('/auth/register', { method: 'POST', body: body })
                .then(function () {
                    toast('注册成功，请登录');
                    mode = 'login';
                    document.getElementById('tabLogin').classList.add('active');
                    document.getElementById('tabReg').classList.remove('active');
                    loginForm();
                }).catch(function (e) { toast(e.message, true); });
        }

        document.getElementById('tabLogin').onclick = function () {
            mode = 'login';
            this.classList.add('active');
            document.getElementById('tabReg').classList.remove('active');
            loginForm();
        };
        document.getElementById('tabReg').onclick = function () {
            mode = 'reg';
            this.classList.add('active');
            document.getElementById('tabLogin').classList.remove('active');
            regForm();
        };
        loginForm();
    }

    // ---------- 学生首页 ----------
    function viewHome(app) {
        var homeUser = getUser() || {};
        var hour = new Date().getHours();
        var greeting = hour < 6 ? '夜深了' : hour < 12 ? '上午好' : hour < 14 ? '中午好' : hour < 18 ? '下午好' : '晚上好';
        var displayName = homeUser.realName || homeUser.username || '同学';
        app.innerHTML =
            '<section class="hero"><div class="hero-text">' +
                '<span class="hero-eyebrow"><i></i>校园兼职 · 智能匹配 · 安全审核</span>' +
                '<h1>' + greeting + '，' + esc(displayName) + '</h1>' +
                '<p>按你的课余时间、意向地点与技能综合匹配排序，岗位信息经过审核，报名进度实时可查。</p>' +
                '<div class="hero-actions">' +
                    '<button class="btn" id="heroJobs">浏览全部岗位</button>' +
                    '<button class="btn btn-ghost" id="heroProfile">完善求职意向</button>' +
                '</div>' +
                '<div class="hero-tags">' +
                    '<span class="hero-chip">' + ICON.pin + '就近校园岗位</span>' +
                    '<span class="hero-chip">' + ICON.shield + '兼职安全提醒</span>' +
                    '<span class="hero-chip">' + ICON.star + '<strong id="heroJobCount">—</strong>&nbsp;个在招岗位</span>' +
                '</div>' +
            '</div>' +
            '<div class="hero-art" aria-hidden="true">' +
                '<span class="hero-blob b1"></span><span class="hero-blob b2"></span>' +
                '<span class="float-card fc1">' + ICON.check + '信息已审核</span>' +
                '<span class="float-card fc2">' + ICON.shield + '安全有提醒</span>' +
            '</div></section>' +
            '<div id="announceBox"></div>' +
            '<div class="section-head"><div class="section-title">为你智能推荐</div>' +
                '<a class="section-more" id="moreJobsRec">查看全部岗位 ›</a></div>' +
            '<div id="recommendBox"><div class="empty">加载中…</div></div>' +
            '<div class="section-head"><div class="section-title">岗位浏览</div>' +
                '<a class="section-more" id="moreJobs">查看全部 ›</a></div>' +
            '<div class="segment" id="browseSeg">' +
                '<button data-k="latest" class="active">最新</button>' +
                '<button data-k="hot">热门</button>' +
                '<button data-k="ON_CAMPUS">校内</button>' +
                '<button data-k="OFF_CAMPUS">校外</button>' +
            '</div>' +
            '<div id="browseBox" class="job-list" style="margin-top:16px"></div>';

        loadRecommend();
        loadBrowse('latest');
        request('/announcements/published').then(function (list) {
            var box = document.getElementById('announceBox');
            if (!box) return;
            list = (list || []).slice(0, 3);
            if (!list.length) { box.innerHTML = ''; return; }
            box.innerHTML = '<div class="card ann-card"><div class="ann-head">' + ICON.shield + '<b>安全公告</b>' +
                '<span class="ann-more">兼职防骗提醒</span></div>' +
                list.map(function (a, i) {
                    return '<details class="ann-item"' + (i === 0 ? ' open' : '') + '>' +
                        '<summary>' + esc(a.title) + '</summary>' +
                        '<p>' + esc(a.content).replace(/\n/g, '<br>') + '</p></details>';
                }).join('') + '</div>';
        }).catch(function () {
            var box = document.getElementById('announceBox');
            if (box) box.innerHTML = '';
        });

        var heroJobs = document.getElementById('heroJobs');
        if (heroJobs) heroJobs.onclick = function () { location.hash = '#/jobs'; };
        var heroProfile = document.getElementById('heroProfile');
        if (heroProfile) heroProfile.onclick = function () { location.hash = '#/profile'; };
        var moreJobs = document.getElementById('moreJobs');
        if (moreJobs) moreJobs.onclick = function () { location.hash = '#/jobs'; };
        var moreJobsRec = document.getElementById('moreJobsRec');
        if (moreJobsRec) moreJobsRec.onclick = function () { location.hash = '#/jobs'; };

        document.getElementById('browseSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('browseSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                loadBrowse(b.getAttribute('data-k'));
            };
        });

        function loadRecommend() {
            document.getElementById('recommendBox').innerHTML = skeletonJobGrid(3);
            Promise.all([
                request('/jobs/recommend'),
                request('/student/profile').catch(function () { return null; })
            ]).then(function (res) {
                var list = res[0];
                var profile = res[1];
                var box = document.getElementById('recommendBox');
                if (!list || !list.length) {
                    if (!profile) {
                        box.innerHTML = '<div class="card">' + emptyBox('暂无推荐。请先在「求职意向」中填写可工作时间、期望薪资和技能。',
                            '<button class="btn" id="goProfile">去填写意向</button>') + '</div>';
                        var gp = document.getElementById('goProfile');
                        if (gp) gp.onclick = function () { location.hash = '#/profile'; };
                    } else {
                        box.innerHTML = '<div class="card">' + emptyBox('暂时没有新的可推荐岗位，你可能已报名当前匹配岗位，可去「找岗位」查看更多。',
                            '<button class="btn" id="goJobs">去找岗位</button>') + '</div>';
                        var gj = document.getElementById('goJobs');
                        if (gj) gj.onclick = function () { location.hash = '#/jobs'; };
                    }
                    return;
                }
                box.innerHTML = '<div class="job-list">' + list.slice(0, 4).map(function (item) {
                    var j = item.job || {};
                    var tags = (item.reasons || [])
                        .filter(function (r) { return !/^(校内|校外)岗位$/.test(r); })
                        .slice(0, 3)
                        .map(function (r) { return '<span class="reason-tag">' + esc(r) + '</span>'; })
                        .join('');
                    var dr = item.difyReason || '';
                    var showDr = !!dr;
                    return '<div class="job-card recommend-card" data-job="' + j.id + '">' +
                        '<div class="job-head"><div class="job-title">' + esc(j.title) + '</div>' +
                        '<div class="score-line"><span class="score-num">' + (item.score != null ? item.score : '') + '</span><span class="muted">匹配分</span></div></div>' +
                        '<div class="badges">' + typeBadge(j.jobType) +
                            (item.highPriority ? '<span class="badge high">高优先</span>' : '') + '</div>' +
                        (tags ? '<div class="reason-tags">' + tags + '</div>' : '') +
                        (showDr ? '<div class="dify-reason">' + esc(dr) + '</div>' : '') +
                        '<div class="job-meta"><span>' + salaryText(j) + '</span><span>' + esc(j.location || '') + '</span></div>' +
                        '<div class="job-ent-line"><span class="ent-name">' + esc(j.enterpriseName || '发布企业') + '</span>' + applyHeatLine(j) + '</div>' +
                    '</div>';
                }).join('') + '</div>';
                bindJobCards(box);
            }).catch(function (e) {
                document.getElementById('recommendBox').innerHTML = emptyBox(e.message);
            });
        }

        function loadBrowse(key) {
            var box = document.getElementById('browseBox');
            box.innerHTML = skJobCards(6);
            var req;
            if (key === 'hot') {
                req = request('/jobs/hot');
            } else if (key === 'ON_CAMPUS' || key === 'OFF_CAMPUS') {
                req = request('/jobs/search' + qs({ jobType: key }));
            } else {
                req = request('/jobs/search');
            }
            req.then(function (list) {
                list = list || [];
                if (key === 'latest') {
                    var countEl = document.getElementById('heroJobCount');
                    if (countEl) countEl.textContent = list.length;
                }
                if (!list.length) {
                    box.innerHTML = '<div class="browse-empty">' + emptyBox(key === 'hot' ? '暂无热门岗位' : '暂无符合条件的岗位') + '</div>';
                    return;
                }
                box.innerHTML = list.slice(0, 8).map(function (j) { return jobCard(j); }).join('');
                bindJobCards(box);
            }).catch(function (e) {
                box.innerHTML = '<div class="browse-empty">' + emptyBox(e.message) + '</div>';
            });
        }
    }

    // ---------- 搜索 ----------
    function viewJobs(app) {
        app.innerHTML =
            '<div class="page-title">搜索岗位</div>' +
            '<div class="page-desc">支持校内/校外、关键词、地点、薪资与工作时间筛选</div>' +
            '<div class="filter-bar">' +
                '<div class="form-item keyword"><label>关键词</label><input id="qKeyword" placeholder="岗位名 / 要求"></div>' +
                '<div class="form-item"><label>类型</label><select id="qType"><option value="">全部</option><option value="ON_CAMPUS">校内</option><option value="OFF_CAMPUS">校外</option></select></div>' +
                '<div class="form-item"><label>地点</label><input id="qLocation"></div>' +
                '<div class="form-item"><label>最低薪资</label><input id="qMin" type="number"></div>' +
                '<div class="form-item"><label>最高薪资</label><input id="qMax" type="number"></div>' +
                '<div class="form-item"><label>工作时间</label><input id="qTime" placeholder="如 周末"></div>' +
                '<button class="btn" id="searchBtn">搜索</button>' +
            '</div>' +
            '<div id="resultBox" class="job-list"></div>';

        function doSearch() {
            var params = {
                keyword: val('qKeyword'), jobType: val('qType'), location: val('qLocation'),
                salaryMin: val('qMin'), salaryMax: val('qMax'), workTime: val('qTime')
            };
            var resultBox = document.getElementById('resultBox');
            resultBox.innerHTML = skJobCards(6);
            request('/jobs/search' + qs(params)).then(function (list) {
                var box = resultBox;
                box.innerHTML = list && list.length ? list.map(function (j) { return jobCard(j); }).join('') : emptyBox('没有符合条件的岗位');
                bindJobCards(box);
            }).catch(function (e) { toast(e.message, true); });
        }
        function val(id) { return document.getElementById(id).value.trim(); }
        document.getElementById('searchBtn').onclick = doSearch;
        doSearch();
    }

    // ---------- 岗位详情 ----------
    function viewJobDetail(app, id) {
        app.innerHTML = '<div class="empty">加载中…</div>';
        Promise.all([
            request('/jobs/' + id),
            request('/assistant/safety-tip' + qs({ jobType: 'ON_CAMPUS' })).catch(function () { return { tip: '' }; })
        ]).then(function (res) {
            var j = res[0];
            var tipReq = j.jobType === 'OFF_CAMPUS'
                ? request('/assistant/safety-tip?jobType=OFF_CAMPUS')
                : Promise.resolve(res[1]);
            tipReq.then(function (tipRes) { render(j, tipRes && tipRes.tip); });
        }).catch(function (e) {
            app.innerHTML = '<div class="card">' + emptyBox(e.message,
                '<button class="btn btn-ghost" onclick="history.back()">返回</button>') + '</div>';
        });

        function row(k, v) {
            return '<div class="detail-row"><div class="k">' + k + '</div><div class="v">' + (v || '—') + '</div></div>';
        }

        function render(j, tip) {
            var u = getUser();
            var extra = j.jobType === 'ON_CAMPUS'
                ? row('校园区域', esc(j.campusArea)) + row('对接部门', esc(j.contactDepartment))
                : row('通勤距离', j.commuteDistance != null ? j.commuteDistance + ' 公里' : '—') +
                  row('是否外出', j.needOut === 1 ? '是' : '否') +
                  row('交通信息', j.trafficInfo === 1 ? '已提供' : '未提供');

            var staffView = u && (u.role === 'ENTERPRISE' || u.role === 'ADMIN');
            function statCell(num, label, cls) {
                return '<div class="trust-stat' + (cls ? ' ' + cls : '') + '">' +
                    '<b>' + Number(num || 0) + '</b><span>' + label + '</span></div>';
            }
            var trustStats = statCell(j.applyCount, '累计报名') +
                (staffView ? statCell(j.pendingCount, '待审核', 'pending') : '') +
                statCell(j.approvedCount, '已录用', 'ok');
            var trustCard =
                '<div class="card trust-card">' +
                    '<h2>' + (staffView ? '报名数据' : '企业与报名情况') + '</h2>' +
                    '<div class="trust-ent">' +
                        '<span class="trust-ent-name">' + esc(j.enterpriseName || '发布企业') + '</span>' +
                        entVerifyBadge(j) +
                    '</div>' +
                    (Number(j.enterpriseViolationCount || 0) > 0
                        ? '<div class="trust-warn">该企业已有 <b>' + Number(j.enterpriseViolationCount) +
                          '</b> 次核实违规记录；若遇到收费、扣押证件或虚假岗位，请谨慎报名并使用下方举报入口。</div>'
                        : '<div class="trust-ok">企业资质与岗位信息以平台审核结果为准，报名前请勿以任何名义缴纳费用。</div>') +
                    '<div class="trust-stats' + (staffView ? ' three' : '') + '">' + trustStats + '</div>' +
                    (staffView
                        ? '<p class="muted trust-note">可在左侧「报名审核」中处理学生申请，审核通过即视为录用。</p>'
                        : '<p class="muted trust-note">报名后进入「待审核」状态，企业审核结果通过站内通知发送；审核前可在「我的报名」中取消。</p>') +
                '</div>';

            app.innerHTML =
                '<div class="detail-grid">' +
                    '<div class="card">' +
                        '<div class="job-head" style="margin-bottom:10px">' +
                            '<div class="page-title" style="margin:0">' + esc(j.title) + '</div>' +
                            '<div class="job-salary">' + salaryText(j) + '</div>' +
                        '</div>' +
                        '<div class="badges" style="margin-bottom:14px">' + typeBadge(j.jobType) +
                            statusBadge(JOB_STATUS, j.status) +
                            (j.suspicious === 1 ? '<span class="badge suspicious">信息待核实</span>' : '') +
                            (j.trustBadge === 1 ? '<span class="badge trust">✓ 资质已核验安心标</span>' : '') +
                            entVerifyBadge(j) +
                            entRiskBadge(j) +
                        '</div>' +
                        row('工作地点', esc(j.location)) +
                        row('工作时间', esc(j.workTime)) +
                        extra +
                        row('报名截止', fmtTime(j.deadline)) +
                        row('岗位要求', esc(j.requirement).replace(/\n/g, '<br>')) +
                        row('岗位描述', esc(j.description).replace(/\n/g, '<br>')) +
                        row('联系方式', esc(j.contact)) +
                        (tip ? '<div class="safety-box">' + esc(tip) + '</div>' : '') +
                        (u && u.role === 'STUDENT'
                            ? '<div class="form-actions" style="margin-top:4px">' +
                                '<button class="btn" id="applyBtn" ' + (j.status !== 'ONLINE' ? 'disabled' : '') + '>立即报名</button>' +
                                '<button class="btn btn-ghost btn-report" id="reportBtn">举报该岗位</button>' +
                              '</div>'
                            : '<div class="muted">仅学生账号可报名</div>') +
                    '</div>' +
                    trustCard +
                '</div>';

            var btn = document.getElementById('applyBtn');
            if (btn) btn.onclick = function () {
                if (!confirm('确认报名「' + j.title + '」？')) return;
                btn.disabled = true;
                request('/student/apply/' + j.id, { method: 'POST' })
                    .then(function () { toast('报名成功，等待企业审核'); location.hash = '#/applications'; })
                    .catch(function (e) { toast(e.message, true); btn.disabled = false; });
            };

            var reportBtn = document.getElementById('reportBtn');
            if (reportBtn) reportBtn.onclick = function () {
                var types = ['收费诈骗', '证件风险', '刷单诈骗', '薪资异常', '虚假岗位', '其他'];
                var mask = adminDialog('举报岗位：' + j.title,
                    '<div class="form-item"><label>举报类型</label><select id="rpType">' +
                        types.map(function (t) { return '<option value="' + t + '">' + t + '</option>'; }).join('') +
                    '</select></div>' +
                    '<div class="form-item" style="margin-top:14px"><label>补充说明</label>' +
                        '<textarea id="rpDetail" rows="4" placeholder="描述你遇到的情况，便于管理员核实"></textarea></div>',
                    '<button class="btn" data-ok>提交举报</button><button class="btn btn-ghost" data-close>取消</button>');
                mask.querySelector('[data-ok]').onclick = function () {
                    var body = {
                        jobId: j.id,
                        reasonType: mask.querySelector('#rpType').value,
                        detail: mask.querySelector('#rpDetail').value.trim()
                    };
                    request('/student/reports', { method: 'POST', body: body })
                        .then(function () { mask.remove(); toast('举报已提交，等待管理员处理'); })
                        .catch(function (e) { toast(e.message, true); });
                };
            };
        }
    }

    // ---------- 求职意向 ----------
    function viewProfile(app) {
        app.innerHTML = '<div class="page-title">我的求职意向</div><div class="page-desc">意向信息用于后端匹配打分与推荐</div>' +
            '<div class="card"><div id="formBox" class="empty">加载中…</div></div>';
        var TIME_OPTS = ['周末全天', '周末上午', '周末下午', '工作日晚上', '工作日白天', '课余时间灵活', '寒暑假可全职'];
        var LOC_OPTS = ['校内（花溪校区）', '观山湖区', '云岩区', '南明区', '花溪区', '乌当区', '白云区', '清镇市'];
        var TIME_MAP = {
            'weekend-day': '周末全天', 'weekend': '周末全天',
            'weekend-morning': '周末上午', 'weekend-afternoon': '周末下午',
            'weekday-night': '工作日晚上', 'weekday-day': '工作日白天', 'flexible': '课余时间灵活'
        };
        var LOC_MAP = {
            'Guanshanhu': '观山湖区', 'guanshanhu': '观山湖区',
            'Huaxi': '花溪区', 'Nanming': '南明区', 'Yunyan': '云岩区',
            'Baiyun': '白云区', 'Wudang': '乌当区'
        };
        function normVal(v, map) { v = (v || '').trim(); return map[v] || v; }
        function selectOptions(opts, val, placeholder) {
            var html = '<option value="">' + esc(placeholder) + '</option>';
            if (val && opts.indexOf(val) < 0) {
                html += '<option value="' + esc(val) + '">' + esc(val) + '（当前）</option>';
            }
            return html + opts.map(function (o) {
                return '<option value="' + esc(o) + '">' + esc(o) + '</option>';
            }).join('');
        }

        request('/student/profile').then(function (p) {
            p = p || {};
            var timeVal = normVal(p.availableTime, TIME_MAP);
            var locVal = normVal(p.intendedLocation, LOC_MAP);
            document.getElementById('formBox').innerHTML =
                '<div class="form-grid">' +
                    '<div class="form-item"><label>可工作时间</label><select id="availableTime">' +
                        selectOptions(TIME_OPTS, timeVal, '请选择可工作时间') + '</select></div>' +
                    '<div class="form-item"><label>意向地点</label><select id="intendedLocation">' +
                        selectOptions(LOC_OPTS, locVal, '请选择意向地点') + '</select></div>' +
                    '<div class="form-item"><label>期望最低薪资（元/时）</label><input id="salMin" type="number" value="' + (p.expectedSalaryMin != null ? p.expectedSalaryMin : '') + '"></div>' +
                    '<div class="form-item"><label>期望最高薪资（元/时）</label><input id="salMax" type="number" value="' + (p.expectedSalaryMax != null ? p.expectedSalaryMax : '') + '"></div>' +
                    '<div class="form-item"><label>技能（用逗号分隔）</label><input id="skills" value="' + esc(p.skills) + '" placeholder="如：文案、演示文稿、收银"></div>' +
                    '<div class="form-item"><label>可接受的岗位类型（可多选）</label>' +
                        '<div class="check-row">' +
                            '<label class="check-pill"><input type="checkbox" id="acceptCampus"> 校内兼职</label>' +
                            '<label class="check-pill"><input type="checkbox" id="acceptOff"> 校外兼职</label>' +
                        '</div></div>' +
                    '<div class="form-item full"><label>自我介绍</label><textarea id="intro">' + esc(p.intro) + '</textarea></div>' +
                '</div>' +
                '<div class="form-actions"><button class="btn" id="saveBtn">保存意向</button></div>';
            document.getElementById('availableTime').value = timeVal || '';
            document.getElementById('intendedLocation').value = locVal || '';
            document.getElementById('acceptCampus').checked = p.acceptOnCampus == null ? true : Number(p.acceptOnCampus) === 1;
            document.getElementById('acceptOff').checked = p.acceptOffCampus == null ? true : Number(p.acceptOffCampus) === 1;
            document.getElementById('saveBtn').onclick = save;
        }).catch(function (e) {
            document.getElementById('formBox').innerHTML = emptyBox(e.message);
        });

        function num(id) { var v = document.getElementById(id).value; return v === '' ? null : Number(v); }
        function save() {
            var campus = document.getElementById('acceptCampus').checked ? 1 : 0;
            var off = document.getElementById('acceptOff').checked ? 1 : 0;
            if (!campus && !off) return toast('请至少选择一种可接受的岗位类型', true);
            var body = {
                availableTime: document.getElementById('availableTime').value,
                intendedLocation: document.getElementById('intendedLocation').value,
                expectedSalaryMin: num('salMin'),
                expectedSalaryMax: num('salMax'),
                skills: document.getElementById('skills').value.trim(),
                acceptOnCampus: campus,
                acceptOffCampus: off,
                intro: document.getElementById('intro').value.trim()
            };
            request('/student/profile', { method: 'PUT', body: body })
                .then(function () { toast('保存成功，推荐结果将更新'); })
                .catch(function (e) { toast(e.message, true); });
        }
    }

    // ---------- 我的报名 ----------
    function viewApplications(app) {
        app.innerHTML =
            '<div class="page-title">我的报名</div>' +
            '<div class="page-desc">查看审核状态，待审核记录可主动取消</div>' +
            '<div class="segment" id="statusSeg">' +
                ['', 'PENDING', 'APPROVED', 'REJECTED', 'CANCELED'].map(function (s, i) {
                    var label = s === '' ? '全部' : APP_STATUS[s];
                    return '<button data-s="' + s + '" class="' + (i === 0 ? 'active' : '') + '">' + label + '</button>';
                }).join('') +
            '</div>' +
            '<div id="listBox" style="margin-top:16px"></div>';

        function load(status) {
            var box = document.getElementById('listBox');
            box.innerHTML = skRows(4);
            request('/student/applications' + qs({ status: status })).then(function (list) {
                if (!list || !list.length) { box.innerHTML = '<div class="card">' + emptyBox('暂无报名记录') + '</div>'; return; }
                box.innerHTML = list.map(function (a) {
                    return '<div class="apply-card apply-job-card" data-id="' + a.id + '" data-job-id="' + a.jobId + '" title="点击查看岗位详情">' +
                        '<div class="apply-head"><div class="apply-title">' + esc(a.jobTitle || ('岗位 #' + a.jobId)) + '</div>' +
                            statusBadge(APP_STATUS, a.status) + '</div>' +
                        '<div class="badges">' + typeBadge(a.jobType) +
                            '<span class="badge">' + salaryText(a) + '</span>' +
                            '<span class="badge">' + esc(a.jobLocation || '') + '</span></div>' +
                        '<div class="apply-meta"><span>报名时间：' + fmtTime(a.applyTime) + '</span>' +
                            '<span>审核时间：' + fmtTime(a.reviewTime) + '</span></div>' +
                        (a.status === 'REJECTED' && a.rejectReason ? '<div class="reject-box">驳回原因：' + esc(a.rejectReason) + '</div>' : '') +
                        '<div class="apply-actions apply-foot">' +
                            (a.status === 'PENDING' ? '<button class="btn btn-ghost btn-sm cancel-btn">取消报名</button>' : '<span></span>') +
                            '<span class="apply-go">岗位详情 ›</span>' +
                        '</div>' +
                    '</div>';
                }).join('');
                box.querySelectorAll('.apply-job-card').forEach(function (card) {
                    card.onclick = function (e) {
                        // 点“取消报名”按钮时不触发卡片跳转
                        if (e.target.closest('.cancel-btn')) return;
                        var jid = card.getAttribute('data-job-id');
                        if (jid) location.hash = '#/job/' + jid;
                    };
                });
                box.querySelectorAll('.cancel-btn').forEach(function (btn) {
                    btn.onclick = function () {
                        var card = btn.closest('.apply-card');
                        var id = card.getAttribute('data-id');
                        if (!confirm('确认取消该报名？')) return;
                        request('/student/application/' + id + '/cancel', { method: 'POST' })
                            .then(function () { toast('已取消'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
            });
        }
        var current = '';
        document.getElementById('statusSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('statusSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                current = b.getAttribute('data-s');
                load(current);
            };
        });
        load('');
    }

    // ---------- 智能助手 ----------
    var QUICK_QUESTIONS = [
        { l: '押金会费', q: '兼职要先交押金、会费、服装费，是骗局吗？' },
        { l: '扣押证件', q: '用人单位扣押身份证合法吗？' },
        { l: '拖欠工资', q: '被拖欠兼职工资该怎么维权？' },
        { l: '通勤安全', q: '校外兼职通勤和夜班要注意什么？' }
    ];
    var GUIDE_ICONS = {
        shield: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg>',
        file: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="8" y1="13" x2="16" y2="13"/><line x1="8" y1="17" x2="13" y2="17"/></svg>',
        wallet: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="6" width="20" height="14" rx="2"/><path d="M2 10h20"/><circle cx="16.5" cy="14" r="1.2"/></svg>',
        pin: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 10c0 7-9 12-9 12s-9-5-9-12a9 9 0 0 1 18 0z"/><circle cx="12" cy="10" r="3"/></svg>',
        warn: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>'
    };
    var GUIDES = [
        { icon: 'shield', t: '收费与押金', s: '先交钱的岗位要高度警惕', q: '兼职要先交押金、会费、服装费，是骗局吗？' },
        { icon: 'file', t: '证件与协议', s: '身份证不能押，约定要写清', q: '用人单位扣押身份证合法吗？兼职协议应该包含哪些内容？' },
        { icon: 'wallet', t: '薪资与维权', s: '保留考勤、聊天和发薪记录', q: '被拖欠兼职工资该怎么维权？' },
        { icon: 'pin', t: '通勤与人身安全', s: '夜班结伴，提前告知行程', q: '校外兼职通勤和夜班要注意什么？' },
        { icon: 'warn', t: '刷单与高薪陷阱', s: '高佣金刷单多为诈骗', q: '刷单返利、高薪日结类兼职可信吗？' }
    ];

    function viewAssistant(app) {
        var isEnt = getUser().role === 'ENTERPRISE';
        app.innerHTML =
            '<div class="page-title">智能助手</div>' +
            '<div class="page-desc">基于兼职安全知识库回答常见问题；回答仅供参考，不参与审核与打分</div>' +
            '<div class="assistant-layout' + (isEnt ? ' ent-layout' : '') + '">' +
                '<div class="card chat-card">' +
                    '<div class="chat-head">' +
                        '<span class="chat-avatar">' + GUIDE_ICONS.shield + '</span>' +
                        '<div><div class="chat-name">星职安全助手</div>' +
                        '<div class="chat-status"><i></i>在线 · 兼职防骗与维权问答</div></div>' +
                    '</div>' +
                    '<div class="chat-window" id="chatBox"><div class="msg bot">你好，我是星职汇安全助手。可以点击下方常见问题，或直接输入你遇到的兼职疑问。</div></div>' +
                    '<div class="quick-chips" id="quickChips">' +
                        QUICK_QUESTIONS.map(function (q) {
                            return '<button class="quick-chip" data-q="' + esc(q.q) + '">' + esc(q.l) + '</button>';
                        }).join('') +
                    '</div>' +
                    '<div class="chat-input"><input id="chatInput" placeholder="输入你的问题，回车发送">' +
                    '<button class="btn" id="sendBtn">发送</button></div>' +
                '</div>' +
                '<aside class="assistant-side">' +
                    '<div class="card guide-card"><h2>安全指南</h2><div class="guide-list">' +
                        GUIDES.map(function (g) {
                            return '<button class="guide-item" data-q="' + esc(g.q) + '">' +
                                '<span class="guide-ico">' + GUIDE_ICONS[g.icon] + '</span>' +
                                '<span class="guide-txt"><b>' + esc(g.t) + '</b><small>' + esc(g.s) + '</small></span>' +
                                '<span class="guide-arrow">›</span></button>';
                        }).join('') +
                    '</div></div>' +
                    (isEnt ?
                        '<div class="card polish-card"><h2>岗位描述润色</h2>' +
                        '<div class="form-item"><textarea id="rawDesc" placeholder="粘贴原始岗位描述，系统只整理表达，不虚构薪资福利"></textarea></div>' +
                        '<div class="form-actions"><button class="btn" id="polishBtn">润色描述</button></div>' +
                        '<div id="polishedBox" class="dify-reason hidden" style="margin-top:12px"></div></div>'
                        : '') +
                '</aside>' +
            '</div>';

        var box = document.getElementById('chatBox');
        var input = document.getElementById('chatInput');

        function scrollBottom() { box.scrollTop = box.scrollHeight; }
        function inlineMd(s) {
            return s
                .replace(/`([^`]+)`/g, '<code>$1</code>')
                .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
        }
        function formatBot(text) {
            var lines = esc(String(text)).replace(/\r\n?/g, '\n').split('\n');
            var html = '', list = null;
            function closeList() { if (list) { html += '</' + list + '>'; list = null; } }
            for (var i = 0; i < lines.length; i++) {
                var t = lines[i].trim();
                if (!t) { closeList(); continue; }
                if (/^(-{3,}|\*{3,})$/.test(t)) { closeList(); html += '<hr>'; continue; }
                var hm = t.match(/^#{1,4}\s+(.*)$/);
                if (hm) { closeList(); html += '<h4>' + inlineMd(hm[1]) + '</h4>'; continue; }
                if (/^&gt;/.test(t)) { closeList(); html += '<blockquote>' + inlineMd(t.replace(/^&gt;\s?/, '')) + '</blockquote>'; continue; }
                var ul = t.match(/^[-*]\s+(.*)$/);
                var ol = t.match(/^\d+[.、]\s+(.*)$/);
                if (ul) {
                    if (list !== 'ul') { closeList(); html += '<ul>'; list = 'ul'; }
                    html += '<li>' + inlineMd(ul[1]) + '</li>';
                } else if (ol) {
                    if (list !== 'ol') { closeList(); html += '<ol>'; list = 'ol'; }
                    html += '<li>' + inlineMd(ol[1]) + '</li>';
                } else {
                    closeList();
                    html += '<p>' + inlineMd(t) + '</p>';
                }
            }
            closeList();
            return html;
        }
        function appendMsg(role, text) {
            var d = document.createElement('div');
            d.className = 'msg ' + role;
            if (role === 'bot') d.innerHTML = formatBot(text);
            else d.textContent = text;
            box.appendChild(d);
            scrollBottom();
            return d;
        }
        function showTyping() {
            var d = document.createElement('div');
            d.className = 'msg bot typing';
            d.innerHTML = '<span></span><span></span><span></span>';
            box.appendChild(d);
            scrollBottom();
            return d;
        }
        function ask(q) {
            q = (q || '').trim();
            if (!q) return;
            appendMsg('me', q);
            input.value = '';
            var typingEl = showTyping();
            request('/assistant/chat', { method: 'POST', body: { query: q } })
                .then(function (d) { typingEl.remove(); appendMsg('bot', d.answer); })
                .catch(function (e) { typingEl.remove(); appendMsg('bot', e.message); });
        }

        document.getElementById('sendBtn').onclick = function () { ask(input.value); };
        input.onkeydown = function (e) { if (e.key === 'Enter') ask(input.value); };
        document.querySelectorAll('#quickChips .quick-chip').forEach(function (b) {
            b.onclick = function () { ask(b.getAttribute('data-q')); };
        });
        document.querySelectorAll('.guide-item').forEach(function (b) {
            b.onclick = function () { ask(b.getAttribute('data-q')); };
        });

        if (isEnt) {
            var POLISH_RISK_LABEL = { HIGH: '高风险', MID: '中风险', LOW: '低风险', NONE: '未命中风险词' };

            function polishList(items) {
                if (!items || !items.length) return '';
                return '<ul>' + items.map(function (x) { return '<li>' + esc(x) + '</li>'; }).join('') + '</ul>';
            }

            function renderPolish(out, d) {
                var level = (d.riskLevel || 'NONE').toLowerCase();
                var notes = d.riskNotes || [];
                var changes = d.changes || [];
                var trace = d.trace || [];
                var hitWords = [];
                (d.riskHits || []).forEach(function (h) {
                    (h.words || []).forEach(function (w) {
                        if (hitWords.indexOf(w) < 0) hitWords.push(w);
                    });
                });

                var html =
                    '<div class="polish-head">' +
                        '<span class="polish-engine">AI 润色 · LangGraph</span>' +
                        '<span class="polish-risk polish-risk-' + level + '">' +
                            (POLISH_RISK_LABEL[d.riskLevel] || d.riskLevel || '—') +
                        '</span>' +
                        (d.degraded ? '<span class="polish-degraded">AI 降级，已保留原文</span>' : '') +
                    '</div>' +
                    '<div class="polish-text">' + esc(d.polished || '') + '</div>';

                if (hitWords.length) {
                    html += '<div class="polish-hitwords">规则命中：' +
                        hitWords.map(function (w) { return '<span class="polish-word">' + esc(w) + '</span>'; }).join('') +
                    '</div>';
                }
                var colsHtml = '';
                if (changes.length) {
                    colsHtml += '<div class="polish-section"><div class="polish-h">调整说明</div>' + polishList(changes) + '</div>';
                }
                if (notes.length) {
                    colsHtml += '<div class="polish-warn"><div class="polish-h">合规提示（需企业确认修改）</div>' + polishList(notes) + '</div>';
                }
                if (colsHtml) {
                    html += '<div class="polish-cols">' + colsHtml + '</div>';
                }
                if (trace.length) {
                    html += '<details class="polish-trace"><summary>查看 Agent 执行过程（' +
                        (d.attempts || d.rounds || 1) + ' 轮）</summary><ol>' +
                        trace.map(function (t) { return '<li>' + esc(t) + '</li>'; }).join('') +
                    '</ol></details>';
                }
                html += '<div class="polish-foot">' +
                    '<button type="button" class="btn polish-apply">应用到岗位描述</button>' +
                    '<button type="button" class="btn polish-copy">复制润色结果</button>' +
                    '<span class="polish-disclaimer">' + esc(d.disclaimer || 'AI 仅整理表达，最终内容由企业确认。') + '</span>' +
                '</div>';

                out.innerHTML = html;
                var copyBtn = out.querySelector('.polish-copy');
                if (copyBtn) {
                    copyBtn.onclick = function () {
                        var text = d.polished || '';
                        if (navigator.clipboard && navigator.clipboard.writeText) {
                            navigator.clipboard.writeText(text).then(
                                function () { toast('已复制润色结果'); },
                                function () { toast('复制失败，请手动选择文本', true); }
                            );
                        } else {
                            toast('请手动选择文本复制', true);
                        }
                    };
                }
                var applyBtn = out.querySelector('.polish-apply');
                if (applyBtn) {
                    applyBtn.onclick = function () {
                        var ta = document.getElementById('rawDesc');
                        if (!ta) { toast('未找到岗位描述输入框，请手动复制', true); return; }
                        ta.value = d.polished || '';
                        ta.dispatchEvent(new Event('input', { bubbles: true }));
                        ta.focus();
                        try { ta.scrollIntoView({ behavior: 'smooth', block: 'center' }); } catch (e) {}
                        toast('已应用到岗位描述，可继续编辑后发布');
                    };
                }
            }

            document.getElementById('polishBtn').onclick = function () {
                var raw = document.getElementById('rawDesc').value.trim();
                if (!raw) return toast('请先输入原始描述', true);
                var out = document.getElementById('polishedBox');
                out.classList.remove('hidden');
                out.innerHTML = '<div class="polish-loading"><span class="polish-spinner"></span>' +
                    'LangGraph 正在润色并做合规复核，约 20-50 秒…</div>';

                var ctrl = new AbortController();
                var timer = setTimeout(function () { ctrl.abort(); }, 150000);
                fetch(AI_AGENT_BASE + '/enterprise/polish', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ rawDescription: raw }),
                    signal: ctrl.signal
                }).then(function (r) {
                    return r.json().then(function (j) { return { ok: r.ok, j: j }; });
                }).then(function (res) {
                    clearTimeout(timer);
                    if (!res.ok || !res.j || res.j.code !== 200 || !res.j.data) {
                        throw new Error((res.j && (res.j.detail || res.j.message)) || 'AI 服务返回异常');
                    }
                    renderPolish(out, res.j.data);
                }).catch(function (err) {
                    clearTimeout(timer);
                    // LangGraph 不可用时回退到原 Java/Dify 润色接口（未配置 Key 时返回原文）
                    request('/assistant/polish', { method: 'POST', body: { rawDescription: raw } })
                        .then(function (d) { out.textContent = (d && d.polished) || raw; })
                        .catch(function () {
                            out.innerHTML = '<div class="polish-error">AI 润色服务暂不可用：' +
                                esc(err.message || '请求超时') + '<br>可稍后重试，或直接使用原文。</div>';
                        });
                });
            };
        }
    }

    // ---------- 通知 ----------
    function viewNotifications(app) {
        app.innerHTML =
            '<div class="page-title">站内通知</div>' +
            '<div class="segment" id="readSeg">' +
                '<button data-r="" class="active">全部</button>' +
                '<button data-r="0">未读</button>' +
                '<button data-r="1">已读</button>' +
            '</div>' +
            '<div class="card" style="margin-top:14px;padding:6px 0" id="listBox"></div>';

        function load(isRead) {
            var box = document.getElementById('listBox');
            box.innerHTML = '<div style="padding:16px 18px">' + skRows(3) + '</div>';
            request('/notification/list' + qs({ isRead: isRead })).then(function (list) {
                if (!list || !list.length) { box.innerHTML = emptyBox('暂无通知'); return; }
                box.innerHTML = list.map(function (n) {
                    return '<div class="notice-item ' + (n.isRead === 0 ? 'unread' : 'read') + '" data-id="' + n.id + '">' +
                        '<div class="notice-dot"></div>' +
                        '<div class="notice-main"><div class="notice-title">' + esc(n.title) + '</div>' +
                        '<div class="notice-content">' + esc(n.content) + '</div></div>' +
                        '<div class="notice-side"><div class="notice-time">' + fmtTime(n.createTime) + '</div>' +
                        '<span class="notice-arrow">›</span></div>' +
                    '</div>';
                }).join('');
                var items = box.querySelectorAll('.notice-item');
                items.forEach(function (el, i) {
                    el.onclick = function () { openDetail(list[i], el); };
                });
            });
        }

        function openDetail(n, el) {
            if (!n) return;
            var wasUnread = n.isRead === 0;
            n.isRead = 1;
            var mask = document.createElement('div');
            mask.className = 'modal-mask';
            mask.innerHTML =
                '<div class="modal notice-modal">' +
                    '<div class="modal-head"><h2>通知详情</h2><button class="modal-close" type="button">×</button></div>' +
                    '<div class="notice-detail">' +
                        '<div class="notice-detail-title">' + esc(n.title) + '</div>' +
                        '<div class="notice-detail-meta"><span>' + fmtTime(n.createTime) + '</span>' +
                            (n.isRead === 0 ? '<span class="notice-tag unread">未读</span>' : '<span class="notice-tag">已读</span>') +
                        '</div>' +
                        '<div class="notice-detail-body">' + esc(n.content || '暂无详细内容') + '</div>' +
                    '</div>' +
                    '<div class="form-actions notice-detail-actions"><button class="btn" id="noticeOk" type="button">我知道了</button></div>' +
                '</div>';
            document.body.appendChild(mask);
            function close() { mask.remove(); }
            mask.querySelector('.modal-close').onclick = close;
            mask.querySelector('#noticeOk').onclick = close;
            mask.onclick = function (e) { if (e.target === mask) close(); };
            if (wasUnread) {
                if (el) { el.classList.remove('unread'); el.classList.add('read'); }
                request('/notification/' + n.id + '/read', { method: 'POST' }).catch(function () {});
            }
        }

        var current = '';
        document.getElementById('readSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('readSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                current = b.getAttribute('data-r');
                load(current);
            };
        });
        load('');
    }

    // ---------- 企业：岗位管理 ----------
    function viewEntJobs(app) {
        app.innerHTML =
            '<div class="page-title">岗位管理</div>' +
            '<div class="page-desc">发布、编辑与下架岗位；校外岗位请尽量补全通勤与对接信息</div>' +
            '<div class="form-actions" style="margin-top:0;margin-bottom:16px">' +
                '<button class="btn" id="addBtn">+ 发布新岗位</button></div>' +
            '<div id="listBox"></div>';

        function load() {
            var box = document.getElementById('listBox');
            box.innerHTML = skRows(5);
            request('/enterprise/jobs').then(function (list) {
                if (!list || !list.length) { box.innerHTML = '<div class="card">' + emptyBox('还没有发布岗位，点击上方按钮发布') + '</div>'; return; }
                box.innerHTML = list.map(function (j) {
                    var auditBox = j.status === 'REJECTED' && j.auditRemark
                        ? '<div class="reject-box">驳回原因：' + esc(j.auditRemark) + '</div>' : '';
                    var pendingTip = j.status === 'PENDING'
                        ? '<div class="audit-tip">岗位审核中，通过后才会对学生展示。</div>' : '';
                    var actions = '<div class="apply-actions">' +
                        '<button class="btn btn-ghost btn-sm edit-btn">' +
                            (j.status === 'REJECTED' ? '修改后重新提交' : '编辑') + '</button>' +
                        ((j.status === 'ONLINE' || j.status === 'PENDING')
                            ? '<button class="btn btn-danger btn-sm off-btn">下架</button>' : '') +
                        '</div>';
                    return '<div class="apply-card" data-id="' + j.id + '">' +
                        '<div class="apply-head"><div class="apply-title">' + esc(j.title) + '</div>' +
                            statusBadge(JOB_STATUS, j.status) + '</div>' +
                        '<div class="badges">' + typeBadge(j.jobType) +
                            '<span class="badge">' + salaryText(j) + '</span>' +
                            (j.suspicious === 1 ? '<span class="badge suspicious">信息待核实</span>' : '') +
                        '</div>' +
                        '<div class="apply-meta"><span>' + esc(j.location) + '</span>' +
                            '<span>截止 ' + fmtTime(j.deadline) + '</span><span>浏览 ' + (j.viewCount || 0) + '</span></div>' +
                        entStatBar(j) +
                        auditBox + pendingTip + actions +
                    '</div>';
                }).join('');
                box.querySelectorAll('.edit-btn').forEach(function (b) {
                    b.onclick = function () { openForm(b.closest('.apply-card').getAttribute('data-id')); };
                });
                box.querySelectorAll('.off-btn').forEach(function (b) {
                    b.onclick = function () {
                        var id = b.closest('.apply-card').getAttribute('data-id');
                        if (!confirm('确认下架该岗位？已报名学生会收到通知。')) return;
                        request('/enterprise/job/' + id + '/offline', { method: 'POST' })
                            .then(function () { toast('已下架'); load(); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
                box.querySelectorAll('.ent-goreview').forEach(function (b) {
                    b.onclick = function () { location.hash = '#/ent/review'; };
                });
            });
        }

        function openForm(id) {
            var job = null;
            var done = function () { renderModal(job); };
            if (id) {
                request('/jobs/' + id).then(function (j) { job = j; done(); });
            } else { done(); }
        }

        function toLocalInput(t) {
            if (!t) return '';
            return String(t).replace('T', ' ').substring(0, 16).replace(' ', 'T');
        }

        function renderModal(j) {
            j = j || {};
            var mask = document.createElement('div');
            mask.className = 'modal-mask';
            mask.innerHTML =
                '<div class="modal"><div class="modal-head"><h2>' + (j.id ? '编辑岗位' : '发布岗位') + '</h2>' +
                    '<button class="modal-close">×</button></div>' +
                '<div class="form-grid">' +
                    field('title', '岗位名称', j.title, true) +
                    '<div class="form-item"><label>类型<span class="req">*</span></label><select id="fType">' +
                        '<option value="ON_CAMPUS">校内</option><option value="OFF_CAMPUS">校外</option></select></div>' +
                    field('location', '工作地点', j.location, true) +
                    field('workTime', '工作时间', j.workTime) +
                    field('campusArea', '校园区域（校内）', j.campusArea) +
                    field('contactDepartment', '对接部门/负责老师（校内）', j.contactDepartment) +
                    field('commuteDistance', '通勤距离公里（校外）', j.commuteDistance, false, 'number') +
                    '<div class="form-item"><label>是否需要外出（校外）</label><select id="fNeedOut"><option value="0">否</option><option value="1">是</option></select></div>' +
                    '<div class="form-item"><label>是否提供交通信息（校外）</label><select id="fTraffic"><option value="1">是</option><option value="0">否</option></select></div>' +
                    field('salaryMin', '薪资下限', j.salaryMin, false, 'number') +
                    field('salaryMax', '薪资上限', j.salaryMax, false, 'number') +
                    '<div class="form-item"><label>报名截止时间<span class="req">*</span></label><input id="fDeadline" type="datetime-local" value="' + toLocalInput(j.deadline) + '"></div>' +
                    field('contact', '联系方式', j.contact) +
                    '<div class="form-item full"><label>校外资质材料说明（选填，供管理员核验安心标）</label>' +
                        '<input id="fQualMaterial" value="' + esc(j.qualMaterial) + '" placeholder="如：营业执照编号、办学/人力服务许可证、对接老师工号等"></div>' +
                    '<div class="form-item full"><label>岗位要求</label><textarea id="fReq">' + esc(j.requirement) + '</textarea></div>' +
                    '<div class="form-item full"><label>岗位描述</label><textarea id="fDesc">' + esc(j.description) + '</textarea></div>' +
                '</div>' +
                '<div class="form-actions"><button class="btn" id="saveJob">保存</button>' +
                '<button class="btn btn-ghost modal-close2">取消</button></div></div>';
            document.body.appendChild(mask);
            document.getElementById('fType').value = j.jobType || 'ON_CAMPUS';
            document.getElementById('fNeedOut').value = j.needOut == null ? '0' : String(j.needOut);
            document.getElementById('fTraffic').value = j.trafficInfo == null ? '1' : String(j.trafficInfo);
            function close() { mask.remove(); }
            mask.querySelector('.modal-close').onclick = close;
            mask.querySelector('.modal-close2').onclick = close;
            mask.querySelector('#saveJob').onclick = function () {
                var deadline = document.getElementById('fDeadline').value;
                function s(id) { var el = document.getElementById(id); return el ? el.value.trim() : ''; }
                function n(id) { var v = s(id); return v === '' ? null : Number(v); }
                if (!s('fTitle') || !s('fLocation') || !deadline) return toast('请填写岗位名称、地点和截止时间', true);
                var body = {
                    id: j.id || null,
                    title: s('fTitle'), jobType: document.getElementById('fType').value,
                    location: s('fLocation'), workTime: s('fWorkTime'),
                    campusArea: s('fCampusArea'), contactDepartment: s('fContactDepartment'),
                    commuteDistance: n('fCommuteDistance'), needOut: Number(document.getElementById('fNeedOut').value),
                    trafficInfo: Number(document.getElementById('fTraffic').value),
                    salaryMin: n('fSalaryMin'), salaryMax: n('fSalaryMax'),
                    deadline: deadline.length === 16 ? deadline + ':00' : deadline,
                    contact: s('fContact'), qualMaterial: s('fQualMaterial'),
                    requirement: s('fReq'), description: s('fDesc')
                };
                request('/enterprise/job', { method: j.id ? 'PUT' : 'POST', body: body })
                    .then(function () {
                        toast(j.id ? '修改已提交，等待重新审核' : '发布成功，等待管理员审核');
                        close(); load();
                    })
                    .catch(function (e) { toast(e.message, true); });
            };
        }

        function field(key, label, value, required, type) {
            var id = 'f' + key.charAt(0).toUpperCase() + key.slice(1);
            return '<div class="form-item"><label>' + label + (required ? '<span class="req">*</span>' : '') + '</label>' +
                '<input id="' + id + '" type="' + (type || 'text') + '" value="' + esc(value) + '"></div>';
        }

        document.getElementById('addBtn').onclick = function () { openForm(null); };
        load();
    }

    // ---------- 企业：报名审核 ----------
    function viewEntReview(app) {
        app.innerHTML =
            '<div class="page-title">报名审核</div>' +
            '<div class="page-desc">通过或驳回学生报名，驳回必须填写原因，结果通过 MQ 异步通知学生</div>' +
            '<div class="segment" id="statusSeg">' +
                ['', 'PENDING', 'APPROVED', 'REJECTED', 'CANCELED'].map(function (s, i) {
                    return '<button data-s="' + s + '" class="' + (i === 0 ? 'active' : '') + '">' +
                        (s === '' ? '全部' : APP_STATUS[s]) + '</button>';
                }).join('') +
            '</div>' +
            '<div id="listBox" style="margin-top:16px"></div>';

        function load(status) {
            var box = document.getElementById('listBox');
            box.innerHTML = skRows(4);
            request('/enterprise/applications' + qs({ status: status })).then(function (list) {
                if (!list || !list.length) { box.innerHTML = '<div class="card">' + emptyBox('暂无报名记录') + '</div>'; return; }
                box.innerHTML = list.map(function (a) {
                    return '<div class="apply-card" data-id="' + a.id + '">' +
                        '<div class="apply-head"><div class="apply-title">' + esc(a.jobTitle || ('岗位 #' + a.jobId)) + '</div>' +
                            statusBadge(APP_STATUS, a.status) + '</div>' +
                        '<div class="apply-meta">' +
                            '<span>学生：' + esc(a.studentName || ('#' + a.studentId)) + '</span>' +
                            '<span>电话：' + esc(a.studentPhone || '未填写') + '</span>' +
                            '<span>报名时间：' + fmtTime(a.applyTime) + '</span></div>' +
                        (a.rejectReason ? '<div class="reject-box">驳回原因：' + esc(a.rejectReason) + '</div>' : '') +
                        (a.status === 'PENDING' ?
                            '<div class="review-bar">' +
                                '<input class="reason-input" placeholder="驳回原因（驳回时必填）">' +
                                '<button class="btn btn-sm approve-btn">通过</button>' +
                                '<button class="btn btn-danger btn-sm reject-btn">驳回</button>' +
                            '</div>' : '') +
                    '</div>';
                }).join('');

                box.querySelectorAll('.approve-btn').forEach(function (b) {
                    b.onclick = function () {
                        var id = b.closest('.apply-card').getAttribute('data-id');
                        if (!confirm('确认通过该报名？')) return;
                        review(id, 'APPROVED', '', load, current);
                    };
                });
                box.querySelectorAll('.reject-btn').forEach(function (b) {
                    b.onclick = function () {
                        var card = b.closest('.apply-card');
                        var id = card.getAttribute('data-id');
                        var reason = card.querySelector('.reason-input').value.trim();
                        if (!reason) return toast('驳回必须填写原因', true);
                        review(id, 'REJECTED', reason, load, current);
                    };
                });
            });
        }
        var current = '';
        document.getElementById('statusSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('statusSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                current = b.getAttribute('data-s');
                load(current);
            };
        });
        load('');
    }

    function review(id, result, reason, reload, status) {
        request('/enterprise/review', {
            method: 'POST',
            body: { applicationId: Number(id), result: result, rejectReason: reason, comment: '' }
        }).then(function () {
            toast(result === 'APPROVED' ? '已通过' : '已驳回');
            reload(status);
        }).catch(function (e) { toast(e.message, true); });
    }

    // ---------- 管理员：数据概览 + 待办 ----------
    var ENT_VERIFY = { PENDING: '待核验', APPROVED: '已通过', REJECTED: '已驳回' };
    var REPORT_STATUS = { PENDING: '待处理', PROCESSED: '已处理', IGNORED: '已忽略' };

    function adminDialog(title, bodyHtml, footHtml) {
        var mask = document.createElement('div');
        mask.className = 'modal-mask';
        mask.innerHTML =
            '<div class="modal admin-modal">' +
                '<div class="modal-head"><h2 style="margin:0;font-size:17px">' + title + '</h2>' +
                '<button class="modal-close" type="button" data-close>×</button></div>' +
                '<div class="admin-dialog-body">' + bodyHtml + '</div>' +
                (footHtml ? '<div class="form-actions" style="margin-bottom:0">' + footHtml + '</div>' : '') +
            '</div>';
        mask.addEventListener('click', function (e) {
            if (e.target === mask || (e.target.hasAttribute && e.target.hasAttribute('data-close'))) mask.remove();
        });
        document.body.appendChild(mask);
        return mask;
    }

    function viewAdmin(app) {
        app.innerHTML =
            '<div class="page-title">数据概览</div>' +
            '<div class="page-desc">核心指标、审核待办与状态分布一览，点击卡片可直达对应处理页。</div>' +
            '<div class="dash-kpi" id="kpiGrid"><div class="card">' + skRows(3) + '</div></div>' +
            '<div class="dash-alerts" id="alertGrid"></div>' +
            '<div class="dash-charts">' +
                '<div class="card chart-card"><div class="chart-head"><h2>岗位状态分布</h2><span class="chart-sub">按审核与上下架状态</span></div><div class="chart-body" id="chartJobs"></div></div>' +
                '<div class="card chart-card"><div class="chart-head"><h2>报名审核分布</h2><span class="chart-sub">学生报名处理进度</span></div><div class="chart-body" id="chartApps"></div></div>' +
                '<div class="card chart-card"><div class="chart-head"><h2>企业核验分布</h2><span class="chart-sub">企业资质认证情况</span></div><div class="chart-body" id="chartEnts"></div></div>' +
                '<div class="card chart-card"><div class="chart-head"><h2>举报处理分布</h2><span class="chart-sub">学生举报处置情况</span></div><div class="chart-body" id="chartReports"></div></div>' +
            '</div>' +
            '<div class="todo-grid">' +
                '<div class="card todo-panel"><div class="todo-head"><h2>待审岗位</h2><a class="section-more" id="moreJobs">全部 ›</a></div><div id="todoJobs"></div></div>' +
                '<div class="card todo-panel"><div class="todo-head"><h2>待核验企业</h2><a class="section-more" id="moreEnts">全部 ›</a></div><div id="todoEnts"></div></div>' +
                '<div class="card todo-panel"><div class="todo-head"><h2>待处理举报</h2><a class="section-more" id="moreReports">全部 ›</a></div><div id="todoReports"></div></div>' +
            '</div>';
        ['moreJobs', 'moreEnts', 'moreReports'].forEach(function (id) {
            var el = document.getElementById(id);
            if (el) el.onclick = function () {
                location.hash = id === 'moreJobs' ? '#/admin/jobs' : id === 'moreEnts' ? '#/admin/enterprises' : '#/admin/reports';
            };
        });

        // ---- 概览图表：零依赖 SVG 环形图 + CSS 条形图，数值直接标注 ----
        var JOB_DEF = [['ONLINE', '招聘中', '#22a06b'], ['PENDING', '待审核', '#f59e0b'], ['REJECTED', '已驳回', '#e0524d'], ['OFFLINE', '已下架', '#9aa3af'], ['EXPIRED', '已截止', '#c3cad3']];
        var APP_DEF = [['PENDING', '待审核', '#f59e0b'], ['APPROVED', '已通过', '#22a06b'], ['REJECTED', '已驳回', '#e0524d'], ['CANCELED', '已取消', '#9aa3af'], ['EXPIRED', '已截止', '#c3cad3']];
        var ENT_DEF = [['APPROVED', '已认证', '#0d9488'], ['PENDING', '待核验', '#f59e0b'], ['REJECTED', '已驳回', '#e0524d']];
        var RPT_DEF = [['PENDING', '待处理', '#e11d48'], ['PROCESSED', '已处理', '#22a06b'], ['IGNORED', '已忽略', '#9aa3af']];

        function distMap(d, key) { return (d.distributions && d.distributions[key]) || {}; }
        function sumMap(m) {
            var s = 0;
            Object.keys(m || {}).forEach(function (k) { s += Number(m[k]) || 0; });
            return s;
        }
        function toSeg(m, defs) {
            return defs.map(function (x) {
                return { label: x[1], color: x[2], value: Number(m[x[0]] || 0) };
            });
        }
        function donutHtml(segs, total, centerLabel) {
            var R = 52, C = 2 * Math.PI * R, gap = 2, acc = 0, arcs = '';
            if (total > 0) {
                segs.forEach(function (s) {
                    if (s.value <= 0) return;
                    var frac = s.value / total;
                    var len = Math.max(frac * C - gap, 0);
                    arcs += '<circle cx="70" cy="70" r="' + R + '" fill="none" stroke="' + s.color +
                        '" stroke-width="15" stroke-dasharray="' + len + ' ' + (C - len) +
                        '" stroke-dashoffset="' + (-acc) + '" transform="rotate(-90 70 70)"/>';
                    acc += frac * C;
                });
            } else {
                arcs = '<circle cx="70" cy="70" r="' + R + '" fill="none" stroke="#eef1f4" stroke-width="15"/>';
            }
            var legend = segs.map(function (s) {
                var pct = total ? Math.round(s.value / total * 100) : 0;
                return '<div class="lg-row">' +
                    '<span class="lg-dot" style="background:' + s.color + '"></span>' +
                    '<span class="lg-label">' + s.label + '</span>' +
                    '<span class="lg-val"><b>' + s.value + '</b>' + (total ? '<i>' + pct + '%</i>' : '') + '</span>' +
                '</div>';
            }).join('');
            return '<div class="donut-wrap"><div class="donut-svg"><svg width="140" height="140" viewBox="0 0 140 140">' + arcs +
                '<text x="70" y="67" text-anchor="middle" class="dn-num">' + total + '</text>' +
                '<text x="70" y="85" text-anchor="middle" class="dn-label">' + (centerLabel || '总数') + '</text>' +
                '</svg></div><div class="donut-legend">' + legend + '</div></div>';
        }
        function barsHtml(segs) {
            var max = 1;
            segs.forEach(function (s) { if (s.value > max) max = s.value; });
            return '<div class="bar-chart">' + segs.map(function (s) {
                var w = s.value ? Math.max(3, s.value / max * 100) : 0;
                return '<div class="bar-row">' +
                    '<div class="bar-label"><span class="lg-dot" style="background:' + s.color + '"></span>' + s.label + '</div>' +
                    '<div class="bar-track"><div class="bar-fill" style="width:' + w + '%;background:' + s.color + '"></div></div>' +
                    '<div class="bar-val"><b>' + s.value + '</b></div>' +
                '</div>';
            }).join('') + '</div>';
        }
        function bindDashLinks() {
            document.querySelectorAll('.dash-kpi [data-href], .dash-alerts [data-href]').forEach(function (el) {
                el.onclick = function () { location.hash = el.getAttribute('data-href'); };
            });
        }

        request('/admin/dashboard').then(function (d) {
            d = d || {};
            var c = d.counts || {};
            var jobM = distMap(d, 'jobStatus');
            var appM = distMap(d, 'applyStatus');
            var entM = distMap(d, 'entVerify');
            var rptM = distMap(d, 'reportStatus');
            var applyTotal = sumMap(appM);
            var reportTotal = sumMap(rptM);
            var onlinePct = c.jobs ? Math.round((c.onlineJobs || 0) / c.jobs * 100) : 0;

            var kpis = [
                { n: c.students, label: '学生用户', color: '#0f766e' },
                { n: c.enterprises, label: '注册企业', color: '#2563eb', href: '#/admin/enterprises', sub: '待核验 ' + (c.pendingEnts || 0) },
                { n: c.jobs, label: '岗位总数', color: '#0d9488', sub: '在招 ' + (c.onlineJobs || 0) },
                { n: c.onlineJobs, label: '在招岗位', color: '#16a34a', href: '#/admin/jobs', sub: '占全部 ' + onlinePct + '%' },
                { n: applyTotal, label: '累计报名', color: '#0891b2', sub: '待审核 ' + (appM.PENDING || 0) },
                { n: c.announcements, label: '安全公告', color: '#7c3aed', href: '#/admin/announcements' },
                { n: c.keywords, label: '启用风险词', color: '#0891b2', href: '#/admin/keywords' }
            ];
            document.getElementById('kpiGrid').innerHTML = kpis.map(function (k) {
                return '<div class="kpi-card' + (k.href ? ' is-link' : '') + '"' +
                    (k.href ? ' data-href="' + k.href + '"' : '') + ' style="--kc:' + k.color + '">' +
                    '<span class="kpi-bar"></span>' +
                    '<div class="kpi-label">' + k.label + '</div>' +
                    '<div class="kpi-num">' + (k.n != null ? k.n : 0) + '</div>' +
                    (k.sub ? '<div class="kpi-sub">' + k.sub + '</div>' : '') +
                '</div>';
            }).join('');

            var alerts = [
                { n: c.pendingJobs, label: '待审岗位', desc: '岗位发布 / 修改等待审核', href: '#/admin/jobs', tone: 'warn' },
                { n: c.pendingEnts, label: '待核验企业', desc: '企业资质认证申请', href: '#/admin/enterprises', tone: 'orange' },
                { n: c.pendingReports, label: '待处理举报', desc: '学生举报等待核实处置', href: '#/admin/reports', tone: 'danger' }
            ];
            document.getElementById('alertGrid').innerHTML = alerts.map(function (a) {
                var clear = Number(a.n || 0) === 0;
                return '<div class="alert-card ' + a.tone + (clear ? ' is-clear' : '') + '" data-href="' + a.href + '">' +
                    '<div class="alert-num">' + (a.n || 0) + '</div>' +
                    '<div class="alert-text"><b>' + a.label + '</b><span>' + (clear ? '已全部处理完毕' : a.desc) + '</span></div>' +
                    '<span class="alert-go">去处理 ›</span>' +
                '</div>';
            }).join('');
            bindDashLinks();

            document.getElementById('chartJobs').innerHTML =
                donutHtml(toSeg(jobM, JOB_DEF), c.jobs != null ? c.jobs : sumMap(jobM), '岗位');
            document.getElementById('chartApps').innerHTML = barsHtml(toSeg(appM, APP_DEF));
            document.getElementById('chartEnts').innerHTML =
                donutHtml(toSeg(entM, ENT_DEF), c.enterprises != null ? c.enterprises : sumMap(entM), '企业');
            document.getElementById('chartReports').innerHTML = barsHtml(toSeg(rptM, RPT_DEF));

            var t = d.todos || {};
            renderTodoJobs(t.jobs || []);
            renderTodoEnts(t.enterprises || []);
            renderTodoReports(t.reports || []);
        }).catch(function (e) {
            document.getElementById('kpiGrid').innerHTML = '<div class="card">' + emptyBox(e.message) + '</div>';
            document.getElementById('alertGrid').innerHTML = '';
            ['chartJobs', 'chartApps', 'chartEnts', 'chartReports'].forEach(function (id) {
                var el = document.getElementById(id);
                if (el) el.innerHTML = '<div class="chart-loading">数据加载失败</div>';
            });
        });

        function emptyLine(text) { return '<div class="todo-empty">' + text + '</div>'; }
        function renderTodoJobs(list) {
            var box = document.getElementById('todoJobs');
            if (!list.length) { box.innerHTML = emptyLine('暂无待审岗位'); return; }
            box.innerHTML = list.map(function (j) {
                return '<div class="todo-line" data-href="#/admin/jobs"><div class="todo-main"><b>' + esc(j.title) + '</b>' +
                    '<span>' + esc(j.enterpriseName || ('企业#' + j.enterpriseUserId)) + '</span></div>' +
                    '<span class="badge pending">待审核</span></div>';
            }).join('');
            box.querySelectorAll('.todo-line').forEach(function (el) {
                el.onclick = function () { location.hash = '#/admin/jobs'; };
            });
        }
        function renderTodoEnts(list) {
            var box = document.getElementById('todoEnts');
            if (!list.length) { box.innerHTML = emptyLine('暂无待核验企业'); return; }
            box.innerHTML = list.map(function (u) {
                return '<div class="todo-line" data-href="#/admin/enterprises"><div class="todo-main"><b>' + esc(u.enterpriseName || u.realName || u.username) + '</b>' +
                    '<span>' + esc(u.realName || '') + ' · ' + esc(u.phone || '未留电话') + '</span></div>' +
                    '<span class="badge pending">待核验</span></div>';
            }).join('');
            box.querySelectorAll('.todo-line').forEach(function (el) {
                el.onclick = function () { location.hash = '#/admin/enterprises'; };
            });
        }
        function renderTodoReports(list) {
            var box = document.getElementById('todoReports');
            if (!list.length) { box.innerHTML = emptyLine('暂无待处理举报'); return; }
            box.innerHTML = list.map(function (r) {
                return '<div class="todo-line" data-href="#/admin/reports"><div class="todo-main"><b>' + esc(r.jobTitle || ('岗位#' + r.jobId)) + '</b>' +
                    '<span>' + esc(r.reasonType) + ' · ' + esc(r.reporterName || ('学生#' + r.reporterId)) + '</span></div>' +
                    '<span class="badge rejected">待处理</span></div>';
            }).join('');
            box.querySelectorAll('.todo-line').forEach(function (el) {
                el.onclick = function () { location.hash = '#/admin/reports'; };
            });
        }
    }

    // ---------- 管理员：企业核验 ----------
    function viewAdminEnterprises(app) {
        app.innerHTML =
            '<div class="page-title">企业账号核验</div>' +
            '<div class="page-desc">审核企业资质，通过后标记为已认证；驳回需填写原因。演示企业 ent1 已默认通过。</div>' +
            '<div class="segment" id="entSeg">' +
                [['PENDING', '待核验'], ['APPROVED', '已通过'], ['REJECTED', '已驳回'], ['', '全部']].map(function (s, i) {
                    return '<button data-s="' + s[0] + '" class="' + (i === 0 ? 'active' : '') + '">' + s[1] + '</button>';
                }).join('') +
            '</div><div id="entBox" style="margin-top:16px"></div>';

        var current = 'PENDING';
        function load(status) {
            var box = document.getElementById('entBox');
            box.innerHTML = skRows(4);
            request('/admin/enterprises' + qs({ status: status })).then(function (list) {
                if (!list || !list.length) { box.innerHTML = '<div class="card">' + emptyBox('暂无相关企业') + '</div>'; return; }
                box.innerHTML = list.map(function (u) {
                    var remark = u.verifyRemark ? '<div class="' + (u.verifyStatus === 'REJECTED' ? 'reject-box' : 'audit-tip') + '">核验意见：' + esc(u.verifyRemark) + '</div>' : '';
                    var ops = u.verifyStatus === 'PENDING'
                        ? '<div class="review-bar"><input class="reason-input" placeholder="驳回原因（驳回时必填，通过可留空）">' +
                          '<button class="btn btn-sm approve-btn">通过核验</button>' +
                          '<button class="btn btn-danger btn-sm reject-btn">驳回</button></div>' : '';
                    var banned = u.publishBanned === 1;
                    var banInfo = banned
                        ? '<div class="ban-box">⛔ 已限制发岗' +
                          (u.banUntil ? '至 ' + fmtTime(u.banUntil) : '（永久）') +
                          (u.banReason ? ' · ' + esc(u.banReason) : '') +
                          ' · 累计核实违规 ' + (u.violationCount || 0) + ' 次</div>' : '';
                    var banOps = banned
                        ? '<div class="review-bar"><button class="btn btn-sm unban-btn">解除发岗限制</button></div>' : '';
                    return '<div class="apply-card" data-id="' + u.id + '">' +
                        '<div class="apply-head"><div class="apply-title">' + esc(u.enterpriseName || u.realName || u.username) + '</div>' +
                            '<div class="badges">' + statusBadge(ENT_VERIFY, u.verifyStatus) +
                            (banned ? '<span class="badge risk-high">发岗受限</span>' : '') + '</div></div>' +
                        '<div class="apply-meta"><span>账号：' + esc(u.username) + '</span>' +
                            '<span>联系人：' + esc(u.realName || '—') + '</span>' +
                            '<span>电话：' + esc(u.phone || '—') + '</span>' +
                            '<span>提交：' + fmtTime(u.createTime) + '</span>' +
                            '<span>违规：' + (u.violationCount || 0) + ' 次</span></div>' +
                        remark + banInfo + ops + banOps +
                    '</div>';
                }).join('');

                box.querySelectorAll('.approve-btn').forEach(function (b) {
                    b.onclick = function () {
                        var card = b.closest('.apply-card');
                        var id = card.getAttribute('data-id');
                        var remark = card.querySelector('.reason-input').value.trim();
                        if (!confirm('确认通过该企业核验？')) return;
                        request('/admin/enterprise/' + id + '/verify', { method: 'POST', body: { approved: true, remark: remark } })
                            .then(function () { toast('已通过核验'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
                box.querySelectorAll('.reject-btn').forEach(function (b) {
                    b.onclick = function () {
                        var card = b.closest('.apply-card');
                        var id = card.getAttribute('data-id');
                        var remark = card.querySelector('.reason-input').value.trim();
                        if (!remark) return toast('驳回必须填写原因', true);
                        request('/admin/enterprise/' + id + '/verify', { method: 'POST', body: { approved: false, remark: remark } })
                            .then(function () { toast('已驳回'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
                box.querySelectorAll('.unban-btn').forEach(function (b) {
                    b.onclick = function () {
                        var id = b.closest('.apply-card').getAttribute('data-id');
                        if (!confirm('确认解除该企业的发岗限制？')) return;
                        request('/admin/enterprise/' + id + '/unban', { method: 'POST' })
                            .then(function () { toast('已解除发岗限制'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
            }).catch(function (e) { box.innerHTML = '<div class="card">' + emptyBox(e.message) + '</div>'; });
        }
        document.getElementById('entSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('entSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                current = b.getAttribute('data-s');
                load(current);
            };
        });
        load(current);
    }

    // ---------- 管理员：举报处理 ----------
    function viewAdminReports(app) {
        app.innerHTML =
            '<div class="page-title">学生举报处理</div>' +
            '<div class="page-desc">核实学生对岗位/企业的举报，可标记处理结果，必要时同步下架被举报岗位。</div>' +
            '<div class="segment" id="rpSeg">' +
                [['PENDING', '待处理'], ['PROCESSED', '已处理'], ['IGNORED', '已忽略'], ['', '全部']].map(function (s, i) {
                    return '<button data-s="' + s[0] + '" class="' + (i === 0 ? 'active' : '') + '">' + s[1] + '</button>';
                }).join('') +
            '</div><div id="rpBox" style="margin-top:16px"></div>';

        var current = 'PENDING';
        function load(status) {
            var box = document.getElementById('rpBox');
            box.innerHTML = skRows(4);
            request('/admin/reports' + qs({ status: status })).then(function (list) {
                if (!list || !list.length) { box.innerHTML = '<div class="card">' + emptyBox('暂无举报记录') + '</div>'; return; }
                box.innerHTML = list.map(function (r) {
                    var handled = r.status !== 'PENDING'
                        ? '<div class="audit-tip">处理结果：' + esc(REPORT_STATUS[r.status] || r.status) +
                          (r.handleRemark ? ' · ' + esc(r.handleRemark) : '') + '</div>' : '';
                    var ops = r.status === 'PENDING'
                        ? '<div class="review-bar rp-ops">' +
                            '<input class="reason-input" placeholder="处理备注（可选）">' +
                            '<label class="check-pill"><input type="checkbox" class="offline-job"> 同时下架岗位</label>' +
                            '<label class="check-pill"><input type="checkbox" class="ban-publish"> 限制企业发岗</label>' +
                            '<select class="ban-days" title="限制发岗时长"><option value="7">限7天</option><option value="30" selected>限30天</option><option value="0">永久</option></select>' +
                            '<button class="btn btn-sm done-btn">标记已处理</button>' +
                            '<button class="btn btn-ghost btn-sm ignore-btn">忽略</button>' +
                            '<span class="ban-hint">收费/刷单/证件类或累计3次核实，系统将自动限制发岗</span>' +
                          '</div>' : '';
                    return '<div class="apply-card" data-id="' + r.id + '">' +
                        '<div class="apply-head"><div class="apply-title">' + esc(r.jobTitle || ('岗位#' + r.jobId)) + '</div>' +
                            statusBadge(REPORT_STATUS, r.status) + '</div>' +
                        '<div class="badges"><span class="badge rejected">' + esc(r.reasonType) + '</span>' +
                            '<span class="badge">举报人：' + esc(r.reporterName || ('学生#' + r.reporterId)) + '</span>' +
                            '<span class="badge">' + fmtTime(r.createTime) + '</span></div>' +
                        (r.detail ? '<div class="job-desc" style="-webkit-line-clamp:4">' + esc(r.detail) + '</div>' : '') +
                        handled + ops +
                    '</div>';
                }).join('');

                box.querySelectorAll('.done-btn').forEach(function (b) {
                    b.onclick = function () {
                        var card = b.closest('.apply-card');
                        var id = card.getAttribute('data-id');
                        var remark = card.querySelector('.reason-input').value.trim();
                        var offline = card.querySelector('.offline-job').checked;
                        var banEl = card.querySelector('.ban-publish');
                        var daysEl = card.querySelector('.ban-days');
                        var body = {
                            action: 'PROCESSED', remark: remark, offlineJob: offline,
                            banPublish: banEl ? banEl.checked : false,
                            banDays: daysEl ? Number(daysEl.value) : 30
                        };
                        request('/admin/report/' + id + '/handle', { method: 'POST', body: body })
                            .then(function () { toast('已处理'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
                box.querySelectorAll('.ignore-btn').forEach(function (b) {
                    b.onclick = function () {
                        var card = b.closest('.apply-card');
                        var id = card.getAttribute('data-id');
                        var remark = card.querySelector('.reason-input').value.trim();
                        request('/admin/report/' + id + '/handle', { method: 'POST', body: { action: 'IGNORED', remark: remark } })
                            .then(function () { toast('已忽略该举报'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
            }).catch(function (e) { box.innerHTML = '<div class="card">' + emptyBox(e.message) + '</div>'; });
        }
        document.getElementById('rpSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('rpSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                current = b.getAttribute('data-s');
                load(current);
            };
        });
        load(current);
    }

    // ---------- 管理员：安全公告 ----------
    function viewAdminAnnouncements(app) {
        app.innerHTML =
            '<div class="section-head" style="margin-top:0"><div class="page-title" style="margin:0">安全公告</div>' +
                '<button class="btn btn-sm" id="addAnn">+ 新建公告</button></div>' +
            '<div class="page-desc">发布防骗提醒与平台通知，已发布内容会展示在学生端首页。</div>' +
            '<div class="segment" id="anSeg">' +
                [['', '全部'], ['PUBLISHED', '已发布'], ['OFFLINE', '已下线']].map(function (s, i) {
                    return '<button data-s="' + s[0] + '" class="' + (i === 0 ? 'active' : '') + '">' + s[1] + '</button>';
                }).join('') +
            '</div><div id="anBox" style="margin-top:16px"></div>';

        var current = '';
        function editor(a) {
            var mask = adminDialog(a ? '编辑公告' : '新建安全公告',
                '<div class="form-item"><label>标题</label><input id="anTitle" maxlength="120" value="' + esc(a ? a.title : '') + '" placeholder="如：警惕先交费后入职类诈骗"></div>' +
                '<div class="form-item" style="margin-top:14px"><label>正文</label><textarea id="anContent" rows="7" placeholder="请输入公告内容">' + esc(a ? a.content : '') + '</textarea></div>' +
                '<div class="form-item" style="margin-top:14px"><label>状态</label><select id="anStatus">' +
                    '<option value="PUBLISHED">立即发布</option><option value="OFFLINE">保存并下线</option></select></div>',
                '<button class="btn" data-ok>保存</button><button class="btn btn-ghost" data-close>取消</button>');
            if (a) mask.querySelector('#anStatus').value = a.status || 'PUBLISHED';
            mask.querySelector('[data-ok]').onclick = function () {
                var body = {
                    title: mask.querySelector('#anTitle').value.trim(),
                    content: mask.querySelector('#anContent').value.trim(),
                    status: mask.querySelector('#anStatus').value
                };
                if (!body.title || !body.content) return toast('标题和正文不能为空', true);
                var p = a
                    ? request('/admin/announcement/' + a.id, { method: 'PUT', body: body })
                    : request('/admin/announcement', { method: 'POST', body: body });
                p.then(function () { mask.remove(); toast('保存成功'); load(current); })
                 .catch(function (e) { toast(e.message, true); });
            };
        }

        function load(status) {
            var box = document.getElementById('anBox');
            box.innerHTML = skRows(3);
            request('/admin/announcements' + qs({ status: status })).then(function (list) {
                if (!list || !list.length) { box.innerHTML = '<div class="card">' + emptyBox('暂无公告，点击右上角新建') + '</div>'; return; }
                box.innerHTML = list.map(function (a) {
                    return '<div class="apply-card" data-id="' + a.id + '">' +
                        '<div class="apply-head"><div class="apply-title">' + esc(a.title) + '</div>' +
                            statusBadge({ PUBLISHED: '已发布', OFFLINE: '已下线' }, a.status) + '</div>' +
                        '<div class="ann-content">' + esc(a.content) + '</div>' +
                        '<div class="apply-meta"><span>更新：' + fmtTime(a.updateTime || a.createTime) + '</span></div>' +
                        '<div class="apply-actions">' +
                            '<button class="btn btn-ghost btn-sm edit-btn">编辑</button>' +
                            '<button class="btn btn-ghost btn-sm toggle-btn">' + (a.status === 'PUBLISHED' ? '下线' : '发布') + '</button>' +
                            '<button class="btn btn-danger btn-sm del-btn">删除</button>' +
                        '</div></div>';
                }).join('');

                box.querySelectorAll('.edit-btn').forEach(function (b) {
                    b.onclick = function () {
                        var id = b.closest('.apply-card').getAttribute('data-id');
                        var a = list.filter(function (x) { return String(x.id) === String(id); })[0];
                        editor(a);
                    };
                });
                box.querySelectorAll('.toggle-btn').forEach(function (b) {
                    b.onclick = function () {
                        var card = b.closest('.apply-card');
                        var id = card.getAttribute('data-id');
                        var pub = b.textContent.trim() === '发布';
                        request('/admin/announcement/' + id + '/status' + qs({ status: pub ? 'PUBLISHED' : 'OFFLINE' }), { method: 'POST' })
                            .then(function () { toast(pub ? '已发布' : '已下线'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
                box.querySelectorAll('.del-btn').forEach(function (b) {
                    b.onclick = function () {
                        var id = b.closest('.apply-card').getAttribute('data-id');
                        if (!confirm('确认删除该公告？')) return;
                        request('/admin/announcement/' + id, { method: 'DELETE' })
                            .then(function () { toast('已删除'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
            }).catch(function (e) { box.innerHTML = '<div class="card">' + emptyBox(e.message) + '</div>'; });
        }
        document.getElementById('addAnn').onclick = function () { editor(null); };
        document.getElementById('anSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('anSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                current = b.getAttribute('data-s');
                load(current);
            };
        });
        load(current);
    }

    // ---------- 管理员：风险关键词 ----------
    function viewAdminKeywords(app) {
        app.innerHTML =
            '<div class="page-title">风险关键词</div>' +
            '<div class="page-desc">维护兼职诈骗与违规用词库，可用于岗位审核时的风险识别提示。</div>' +
            '<div class="filter-bar">' +
                '<div class="form-item keyword"><label>关键词</label><input id="kwWord" placeholder="如：押金、刷单"></div>' +
                '<div class="form-item"><label>分类</label><input id="kwCat" placeholder="如：收费诈骗" value="综合风险"></div>' +
                '<button class="btn" id="kwAdd">添加</button>' +
            '</div>' +
            '<div class="segment" id="kwSeg">' +
                [['', '全部'], ['1', '启用中'], ['0', '已停用']].map(function (s, i) {
                    return '<button data-e="' + s[0] + '" class="' + (i === 0 ? 'active' : '') + '">' + s[1] + '</button>';
                }).join('') +
            '</div><div id="kwBox" class="kw-list" style="margin-top:16px"></div>';

        var enabled = '';
        function load() {
            var box = document.getElementById('kwBox');
            box.innerHTML = skRows(3);
            request('/admin/keywords' + qs({ enabled: enabled })).then(function (list) {
                if (!list || !list.length) { box.innerHTML = '<div class="card">' + emptyBox('暂无关键词') + '</div>'; return; }
                box.innerHTML = list.map(function (k) {
                    return '<div class="kw-chip' + (k.enabled === 1 ? ' on' : ' off') + '" data-id="' + k.id + '">' +
                        '<div class="kw-main"><b>' + esc(k.word) + '</b><span class="badge">' + esc(k.category || '综合风险') + '</span></div>' +
                        '<div class="kw-ops"><button class="kw-toggle" title="启用/停用">' + (k.enabled === 1 ? '停用' : '启用') + '</button>' +
                        '<button class="kw-del" title="删除">删除</button></div></div>';
                }).join('');
                box.querySelectorAll('.kw-toggle').forEach(function (b) {
                    b.onclick = function () {
                        var id = b.closest('.kw-chip').getAttribute('data-id');
                        request('/admin/keyword/' + id + '/toggle', { method: 'POST' })
                            .then(function () { load(); }).catch(function (e) { toast(e.message, true); });
                    };
                });
                box.querySelectorAll('.kw-del').forEach(function (b) {
                    b.onclick = function () {
                        var id = b.closest('.kw-chip').getAttribute('data-id');
                        if (!confirm('确认删除该关键词？')) return;
                        request('/admin/keyword/' + id, { method: 'DELETE' })
                            .then(function () { toast('已删除'); load(); }).catch(function (e) { toast(e.message, true); });
                    };
                });
            }).catch(function (e) { box.innerHTML = '<div class="card">' + emptyBox(e.message) + '</div>'; });
        }
        document.getElementById('kwAdd').onclick = function () {
            var word = document.getElementById('kwWord').value.trim();
            var category = document.getElementById('kwCat').value.trim();
            if (!word) return toast('请输入关键词', true);
            request('/admin/keyword', { method: 'POST', body: { word: word, category: category } })
                .then(function () { document.getElementById('kwWord').value = ''; toast('已添加'); load(); })
                .catch(function (e) { toast(e.message, true); });
        };
        document.getElementById('kwSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('kwSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                enabled = b.getAttribute('data-e');
                load();
            };
        });
        load();
    }

    // ---------- 管理员：LangGraph AI 审核建议 ----------
    var AI_DECISION = {
        APPROVE: { cls: 'ok', label: '建议通过' },
        REJECT: { cls: 'danger', label: '建议驳回' },
        MANUAL: { cls: 'warn', label: '建议人工复核' }
    };
    var AI_RISK_LABEL = { HIGH: '高风险', MID: '中风险', LOW: '低风险', NONE: '无明显风险' };

    function aiList(arr) {
        if (!arr || !arr.length) return '';
        return '<ul class="ai-list">' + arr.map(function (x) {
            return '<li>' + esc(x) + '</li>';
        }).join('') + '</ul>';
    }

    function aiLoadingHtml() {
        return '<div class="ai-loading"><span class="ai-spinner"></span>' +
            '<div>LangGraph 正在聚合岗位、企业、举报与风险规则，并生成、复核建议，通常需要 20–50 秒…</div></div>';
    }

    function aiResultHtml(d, canFillReject) {
        var dec = AI_DECISION[d.decision] || AI_DECISION.MANUAL;
        var risk = AI_RISK_LABEL[d.riskLevel] || d.riskLevel || '—';
        var confidence = '';
        if (d.confidence !== null && d.confidence !== undefined && !isNaN(Number(d.confidence))) {
            var c = Number(d.confidence);
            var pct = c <= 1 ? Math.round(c * 100) : Math.round(c);
            confidence = '<span class="ai-conf">置信度 ' + pct + '%</span>';
        }

        var hitsHtml = '';
        if (d.ruleHits && d.ruleHits.length) {
            hitsHtml = '<div class="ai-hits">' + d.ruleHits.map(function (h) {
                return '<span class="ai-hit ' + esc((h.level || '').toLowerCase()) + '">' + esc(h.message) + '</span>';
            }).join('') + '</div>';
        }

        var draftHtml = '';
        if (d.rejectDraft) {
            draftHtml = '<div class="ai-draft"><div class="ai-draft-label">驳回理由草稿（可在下方输入框修改）</div>' +
                '<div class="ai-draft-text">' + esc(d.rejectDraft) + '</div>';
            if (canFillReject) {
                draftHtml += '<button type="button" class="btn btn-sm ai-fill-reject">填入驳回输入框</button>';
            }
            draftHtml += '</div>';
        }

        var traceHtml = '';
        if (d.trace && d.trace.length) {
            traceHtml = '<details class="ai-trace"><summary>查看 Agent 执行过程（' +
                (d.rounds || 0) + ' 轮建议/复核）</summary>' + aiList(d.trace) + '</details>';
        }

        var warnHtml = '';
        if (d.warnings && d.warnings.length) {
            warnHtml = '<div class="ai-warn">' + d.warnings.map(esc).join('<br>') + '</div>';
        }

        return '<div class="ai-head">' +
                '<span class="ai-decision ' + dec.cls + '">' + dec.label + '</span>' +
                '<span class="ai-risk">风险：' + esc(risk) + '</span>' +
                confidence +
                (d.degraded ? '<span class="ai-degraded">规则降级模式</span>' : '') +
            '</div>' +
            (d.summary ? '<p class="ai-summary">' + esc(d.summary) + '</p>' : '') +
            hitsHtml +
            (d.evidence && d.evidence.length ? '<div class="ai-section-label">关键依据</div>' + aiList(d.evidence) : '') +
            draftHtml +
            (d.actions && d.actions.length ? '<div class="ai-section-label">建议动作</div>' + aiList(d.actions) : '') +
            warnHtml +
            traceHtml +
            '<div class="ai-disclaimer">' + esc(d.disclaimer || 'AI 仅提供建议，最终审核由管理员确认。') + '</div>';
    }

    function bindAdminAiAudit(box) {
        box.querySelectorAll('.ai-audit-btn').forEach(function (btn) {
            btn.onclick = function () {
                var card = btn.closest('.apply-card');
                if (!card) return;
                var panel = card.querySelector('.ai-audit-panel');
                if (!panel) return;

                if (!panel.classList.contains('hidden')) {
                    panel.classList.add('hidden');
                    return;
                }
                panel.classList.remove('hidden');
                if (panel.getAttribute('data-loaded') === '1') return;

                var jobId = card.getAttribute('data-id');
                var canFillReject = !!card.querySelector('.reason-input');

                function load() {
                    panel.setAttribute('data-loaded', '0');
                    panel.innerHTML = aiLoadingHtml();
                    var ctrl = new AbortController();
                    var timer = setTimeout(function () { ctrl.abort(); }, 150000);

                    fetch(AI_AGENT_BASE + '/admin/audit', {
                        method: 'POST',
                        headers: {
                            'Content-Type': 'application/json',
                            'Authorization': 'Bearer ' + getToken()
                        },
                        body: JSON.stringify({ jobId: Number(jobId) }),
                        signal: ctrl.signal
                    }).then(function (resp) {
                        return resp.json().catch(function () { return {}; }).then(function (body) {
                            if (!resp.ok) {
                                throw new Error(body.detail || body.message || ('AI 服务请求失败（' + resp.status + '）'));
                            }
                            return body.data || body;
                        });
                    }).then(function (d) {
                        clearTimeout(timer);
                        panel.setAttribute('data-loaded', '1');
                        panel.innerHTML = aiResultHtml(d, canFillReject);
                        var fillBtn = panel.querySelector('.ai-fill-reject');
                        if (fillBtn) {
                            fillBtn.onclick = function () {
                                var input = card.querySelector('.reason-input');
                                if (!input) { toast('当前卡片没有驳回输入框', true); return; }
                                input.value = d.rejectDraft || '';
                                input.focus();
                                toast('已填入驳回原因，请人工确认后点击驳回');
                            };
                        }
                    }).catch(function (err) {
                        clearTimeout(timer);
                        var msg = err.name === 'AbortError' ? '请求超时，AI 服务可能仍在处理，请稍后重试。' : err.message;
                        panel.innerHTML = '<div class="ai-error">' + esc(msg) +
                            ' <button type="button" class="btn btn-ghost btn-sm ai-retry">重试</button></div>';
                        var retry = panel.querySelector('.ai-retry');
                        if (retry) retry.onclick = load;
                    });
                }

                load();
            };
        });
    }

    // ---------- 管理员：岗位审核 ----------
    function viewAdminJobs(app) {
        app.innerHTML =
            '<div class="page-title">岗位审核</div>' +
            '<div class="page-desc">通过后岗位上架展示；驳回必须填写原因，结果通过站内通知发送给企业。</div>' +
            '<div class="segment" id="auditSeg">' +
                [['PENDING', '待审核'], ['ONLINE', '已通过'], ['REJECTED', '已驳回'], ['', '全部']].map(function (s, i) {
                    return '<button data-s="' + s[0] + '" class="' + (i === 0 ? 'active' : '') + '">' + s[1] + '</button>';
                }).join('') +
            '</div>' +
            '<div id="listBox" style="margin-top:16px"></div>';

        var current = 'PENDING';

        function load(status) {
            var box = document.getElementById('listBox');
            box.innerHTML = skRows(4);
            request('/admin/jobs' + qs({ status: status })).then(function (list) {
                if (!list || !list.length) {
                    box.innerHTML = '<div class="card">' + emptyBox('暂无相关岗位') + '</div>';
                    return;
                }
                box.innerHTML = list.map(function (j) {
                    var audit = '';
                    if (j.auditRemark) {
                        audit = j.status === 'REJECTED'
                            ? '<div class="reject-box">驳回原因：' + esc(j.auditRemark) + '</div>'
                            : '<div class="audit-tip">审核意见：' + esc(j.auditRemark) + '</div>';
                    }
                    var ops = j.status === 'PENDING'
                        ? '<div class="review-bar">' +
                            '<input class="reason-input" placeholder="驳回原因（驳回时必填）">' +
                            '<button class="btn btn-sm approve-btn">通过</button>' +
                            '<button class="btn btn-danger btn-sm reject-btn">驳回</button>' +
                          '</div>' : '';
                    var trustOps = (j.status === 'ONLINE' && j.jobType === 'OFF_CAMPUS')
                        ? '<div class="review-bar trust-bar">' +
                            '<input class="reason-input trust-remark" placeholder="资质核验备注（可选）">' +
                            (j.trustBadge === 1
                                ? '<button class="btn btn-ghost btn-sm untrust-btn">撤销安心标</button>'
                                : '<button class="btn btn-sm trust-btn">核验通过 · 授安心标</button>') +
                          '</div>' : '';
                    var aiBtnLabel = j.status === 'PENDING' ? 'AI 审核建议' : 'AI 复核';
                    var aiBlock = '<div class="ai-audit">' +
                        '<button type="button" class="btn btn-ghost btn-sm ai-audit-btn">✦ ' + aiBtnLabel + '</button>' +
                        '<div class="ai-audit-panel hidden"></div>' +
                    '</div>';
                    var riskBadge = j.riskLevel === 'HIGH'
                        ? '<span class="badge risk-high">高风险词：' + esc(j.riskHits || '') + '</span>'
                        : (j.riskLevel === 'MID'
                            ? '<span class="badge risk-mid">风险提示：' + esc(j.riskHits || '') + '</span>' : '');
                    var qualLine = j.qualMaterial
                        ? '<div class="audit-tip">企业资质材料：' + esc(j.qualMaterial) + '</div>' : '';
                    return '<div class="apply-card" data-id="' + j.id + '">' +
                        '<div class="apply-head"><div class="apply-title">' + esc(j.title) + '</div>' +
                            statusBadge(JOB_STATUS, j.status) + '</div>' +
                        '<div class="badges">' + typeBadge(j.jobType) +
                            '<span class="badge">' + salaryText(j) + '</span>' +
                            (j.suspicious === 1 ? '<span class="badge suspicious">信息待核实</span>' : '') +
                            riskBadge +
                            (j.trustBadge === 1 ? '<span class="badge trust">✓ 资质已核验</span>' : '') +
                        '</div>' +
                        '<div class="apply-meta">' +
                            '<span>企业：' + esc(j.enterpriseName || ('#' + j.enterpriseUserId)) + '</span>' +
                            '<span>' + esc(j.location || '') + '</span>' +
                            '<span>时间：' + esc(j.workTime || '面议') + '</span>' +
                            '<span>截止 ' + fmtTime(j.deadline) + '</span></div>' +
                        (j.description ? '<div class="job-desc" style="-webkit-line-clamp:3">' + esc(j.description) + '</div>' : '') +
                        qualLine + audit + aiBlock + ops + trustOps +
                    '</div>';
                }).join('');

                box.querySelectorAll('.approve-btn').forEach(function (b) {
                    b.onclick = function () {
                        var id = b.closest('.apply-card').getAttribute('data-id');
                        if (!confirm('确认通过该岗位审核并上架？')) return;
                        request('/admin/job/' + id + '/approve', { method: 'POST' })
                            .then(function () { toast('已通过并上架'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });
                box.querySelectorAll('.reject-btn').forEach(function (b) {
                    b.onclick = function () {
                        var card = b.closest('.apply-card');
                        var id = card.getAttribute('data-id');
                        var reason = card.querySelector('.reason-input').value.trim();
                        if (!reason) return toast('驳回必须填写原因', true);
                        request('/admin/job/' + id + '/reject' + qs({ remark: reason }), { method: 'POST' })
                            .then(function () { toast('已驳回并通知企业'); load(current); })
                            .catch(function (e) { toast(e.message, true); });
                    };
                });

                function bindTrust(selector, enabled, okText) {
                    box.querySelectorAll(selector).forEach(function (b) {
                        b.onclick = function () {
                            var card = b.closest('.apply-card');
                            var id = card.getAttribute('data-id');
                            var remarkEl = card.querySelector('.trust-remark');
                            var remark = remarkEl ? remarkEl.value.trim() : '';
                            if (!confirm(okText)) return;
                            request('/admin/job/' + id + '/trust' + qs({ enabled: enabled, remark: remark }),
                                { method: 'POST' })
                                .then(function () { toast(enabled ? '已授予安心标' : '已撤销安心标'); load(current); })
                                .catch(function (e) { toast(e.message, true); });
                        };
                    });
                }
                bindTrust('.trust-btn', true, '确认该校外岗资质核验通过并授予安心标？');
                bindTrust('.untrust-btn', false, '确认撤销该岗位的安心标？');
                bindAdminAiAudit(box);
            }).catch(function (e) {
                document.getElementById('listBox').innerHTML = '<div class="card">' + emptyBox(e.message) + '</div>';
            });
        }

        document.getElementById('auditSeg').querySelectorAll('button').forEach(function (b) {
            b.onclick = function () {
                document.getElementById('auditSeg').querySelectorAll('button').forEach(function (x) { x.classList.remove('active'); });
                b.classList.add('active');
                current = b.getAttribute('data-s');
                load(current);
            };
        });
        load(current);
    }

    // ---------- 路由 ----------
    var ROUTES = [
        [/^#\/home$/, viewHome, ['STUDENT']],
        [/^#\/jobs$/, viewJobs, ['STUDENT']],
        [/^#\/job\/(\d+)$/, viewJobDetail, ['STUDENT', 'ENTERPRISE']],
        [/^#\/profile$/, viewProfile, ['STUDENT']],
        [/^#\/applications$/, viewApplications, ['STUDENT']],
        [/^#\/assistant$/, viewAssistant, ['STUDENT', 'ENTERPRISE']],
        [/^#\/notifications$/, viewNotifications, ['STUDENT', 'ENTERPRISE']],
        [/^#\/ent\/jobs$/, viewEntJobs, ['ENTERPRISE']],
        [/^#\/ent\/review$/, viewEntReview, ['ENTERPRISE']],
        [/^#\/admin$/, viewAdmin, ['ADMIN']],
        [/^#\/admin\/jobs$/, viewAdminJobs, ['ADMIN']],
        [/^#\/admin\/enterprises$/, viewAdminEnterprises, ['ADMIN']],
        [/^#\/admin\/reports$/, viewAdminReports, ['ADMIN']],
        [/^#\/admin\/announcements$/, viewAdminAnnouncements, ['ADMIN']],
        [/^#\/admin\/keywords$/, viewAdminKeywords, ['ADMIN']]
    ];

    function render() {
        var app = document.getElementById('app');
        var u = getUser();
        var hash = location.hash || '';

        if (!getToken() || !u) {
            document.body.classList.add('no-side');
            document.getElementById('topbar').classList.add('hidden');
            viewLogin(app);
            return;
        }

        renderTopbar();

        if (!hash || hash === '#/' || hash === '#/login') {
            location.hash = defaultHash(u.role);
            return;
        }

        for (var i = 0; i < ROUTES.length; i++) {
            var m = hash.match(ROUTES[i][0]);
            if (m) {
                var roles = ROUTES[i][2];
                if (roles && roles.indexOf(u.role) === -1) {
                    location.hash = defaultHash(u.role);
                    return;
                }
                window.scrollTo(0, 0);
                ROUTES[i][1].apply(null, [app].concat(m.slice(1)));
                highlightNav();
                return;
            }
        }
        location.hash = defaultHash(u.role);
    }

    window.addEventListener('hashchange', render);
    render();
})();
