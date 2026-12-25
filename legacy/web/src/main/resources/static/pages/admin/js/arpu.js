(function (w) {
    'use strict';
    var lastJson = '';
    var batchRows = [];
    var activitiesCache = null;
    var Tools = w.AdminTools;
    var byId = Tools.byId;
    var escapeHtml = Tools.escapeHtml;
    var numeric = Tools.numberOrNull;
    var numberText = Tools.numberText;

    var BANDS = [
        {lo: 0, hi: 50, normal: '3GB', member: '3GB会员'},
        {lo: 50, hi: 80, normal: '10GB', member: '10GB会员'},
        {lo: 80, hi: 120, normal: '20GB', member: '20GB会员'},
        {lo: 120, hi: 200, normal: '30GB 全球通银卡', member: '30GB会员 银卡'},
        {lo: 200, hi: Infinity, normal: '50GB 全球通金卡', member: '50GB会员 金卡'}
    ];
    var QR_BANDS = [
        {lo: 38, hi: 78, name: '38-78 元档', gift: '每月赠费 20 元'},
        {lo: 78, hi: 128, name: '78-128 元档', gift: '每月赠费 40 元'},
        {lo: 128, hi: 238, name: '128-238 元档', gift: '每月赠费 60 元'},
        {lo: 238, hi: Infinity, name: '238 元以上档', gift: '每月赠费 100 元'}
    ];

    function validPhone(phone) {
        return /^1[3-9]\d{9}$/.test(phone);
    }

    function copyText(text, msgId, okText) {
        if (!text) return;
        if (!navigator.clipboard) {
            return AppDialog.prompt('复制内容', text, '复制');
        }
        navigator.clipboard.writeText(text).then(function () {
            if (msgId) Admin.msg(msgId, okText || '已复制到剪贴板', true);
        });
    }

    function commitFee(avg) {
        var rounded = Math.round(avg);
        return rounded % 5 === 0 ? rounded + 5 : Math.ceil(rounded / 5) * 5;
    }

    function matchBand(list, value) {
        for (var i = 0; i < list.length; i++) {
            if (value >= list[i].lo && value < list[i].hi) return list[i];
        }
        return null;
    }

    /** 通用手机号查询执行器（复用校验、按钮态、错误提示） */
    function runPhoneQuery(opts) {
        var phone = byId(opts.phoneId).value.trim();
        var button = byId(opts.buttonId);
        var resultEl = byId(opts.resultId);
        if (!validPhone(phone)) {
            resultEl.hidden = true;
            return Admin.msg(opts.msgId, '请输入 11 位有效手机号', false);
        }
        button.disabled = true;
        Admin.msg(opts.msgId, opts.loadingText || '正在查询…');
        var payload = opts.buildPayload ? opts.buildPayload(phone) : {phoneNo: phone};
        Admin.post(opts.path, payload).then(function (data) {
            if (data.code !== 0) {
                resultEl.hidden = true;
                return Admin.msg(opts.msgId, data.msg || '查询失败', false);
            }
            opts.onSuccess(data);
            Admin.msg(opts.msgId, opts.doneText || '查询完成。', true);
        }).catch(function () {
            resultEl.hidden = true;
            Admin.msg(opts.msgId, '网络错误，请稍后重试', false);
        }).finally(function () {
            button.disabled = false;
        });
    }

    /* ---------------- 子页签切换 ---------------- */
    w.switchArpuTab = function (tab) {
        var buttons = document.querySelectorAll('#arpuSubtabs .arpu-subtab');
        for (var i = 0; i < buttons.length; i++) {
            buttons[i].classList.toggle('active', buttons[i].getAttribute('data-arpu-tab') === tab);
        }
        var panes = document.querySelectorAll('#panel-arpu .arpu-pane');
        for (var j = 0; j < panes.length; j++) {
            panes[j].classList.toggle('active', panes[j].id === 'arpu-pane-' + tab);
        }
        if (tab === 'eligibility') {
            var p = byId('arpuPhone').value.trim();
            if (p && !byId('eligPhone').value.trim()) byId('eligPhone').value = p;
            w.loadArpuPolls();
        }
        if (tab === 'activities' && !activitiesCache) {
            loadArpuActivities();
        }
    };

    /* ---------------- 1. 单号 ARPU ---------------- */
    function stat(label, value, foot, apiValue) {
        var api = numeric(apiValue);
        return '<div class="arpu-stat"><span class="arpu-stat-label">' + escapeHtml(label) +
            '</span><strong class="arpu-stat-value">' + escapeHtml(numberText(value)) +
            '</strong><span class="arpu-stat-foot">' + escapeHtml(foot) +
            (api === null ? '' : '<span class="arpu-stat-api">官方参考 ' + escapeHtml(api.toFixed(2)) + '</span>') +
            '</span></div>';
    }

    function renderStats(data, payload) {
        var calculated = data.calculated || {};
        byId('arpuStats').innerHTML = [
            stat('近 3 个月平均值', calculated.average3, '按 ' + (Number(calculated.available3) || 0) + ' 个可用月份计算', payload.avg_3),
            stat('近 6 个月平均值', calculated.average6, '按 ' + (Number(calculated.available6) || 0) + ' 个可用月份计算', payload.avg_6)
        ].join('');
    }

    function renderTiers(calculated) {
        var avg3 = numeric(calculated.average3);
        var avg6 = numeric(calculated.average6);
        var card = byId('arpuTierCard');
        if (avg3 === null && avg6 === null) {
            card.hidden = true;
            return;
        }
        var fee = avg6 === null ? null : commitFee(avg6);
        var band = fee === null ? null : matchBand(BANDS, fee);
        var qr = avg3 === null ? null : matchBand(QR_BANDS, avg3);
        byId('arpuTiers').innerHTML = [
            '<div class="arpu-tier-item"><span>好礼多多（新）</span><strong>' + escapeHtml(band ? band.normal : '—') +
                '</strong><small>' + (fee === null ? '暂无数据' : '月承诺低消 ' + fee + ' 元') + '</small></div>',
            '<div class="arpu-tier-item"><span>好礼多多（会员版）</span><strong>' + escapeHtml(band ? band.member : '—') +
                '</strong><small>' + (fee === null ? '暂无数据' : '月承诺低消 ' + (fee + 5) + ' 元') + '</small></div>',
            '<div class="arpu-tier-item"><span>权益回馈档位</span><strong>' + escapeHtml(qr ? qr.name : (avg3 === null ? '—' : '未达 38 元门槛')) +
                '</strong><small>' + escapeHtml(qr ? qr.gift : '按近 3 月 ARPU 落档') + '</small></div>',
            '<div class="arpu-tier-item"><span>回馈月承诺低消</span><strong>' + (qr ? escapeHtml(avg3.toFixed(2) + ' 元') : '—') +
                '</strong><small>以二次确认短信为准</small></div>'
        ].join('');
        card.hidden = false;
    }

    function renderMonthly(payload) {
        var rows = Array.isArray(payload.arpu) ? payload.arpu : [];
        byId('arpuMonthly').innerHTML = rows.length ? rows.map(function (item) {
            var value = item && item.arpu;
            var parsed = numeric(value);
            return '<tr><td>' + escapeHtml(item && item.month ? item.month : '-') + '</td><td class="' +
                (parsed === null ? 'arpu-unavailable' : 'arpu-number') + '">' +
                escapeHtml(parsed === null ? (value || '暂不可用') : parsed.toFixed(2)) +
                '</td><td>' + (parsed === null ? '<span class="badge badge-bad">暂不可用</span>' :
                    '<span class="badge badge-ok">可计算</span>') + '</td></tr>';
        }).join('') : '<tr><td colspan="3">接口未返回月度明细</td></tr>';
    }

    function renderArpu(data) {
        var payload = data.data || {};
        lastJson = JSON.stringify(payload.raw || payload, null, 2);
        renderStats(data, payload);
        renderTiers(data.calculated || {});
        renderMonthly(payload);
        byId('arpuRawJson').textContent = lastJson;
        byId('arpuRequestUrl').textContent = data.requestUrl || '';
        byId('arpuRequestUrl').hidden = !data.requestUrl;
        byId('arpuResult').hidden = false;
    }

    w.checkArpu = function () {
        runPhoneQuery({
            phoneId: 'arpuPhone',
            buttonId: 'arpuQueryButton',
            msgId: 'arpuMsg',
            resultId: 'arpuResult',
            path: '/arpu/check',
            loadingText: '正在直连官方接口查询…',
            doneText: '查询完成。',
            onSuccess: renderArpu
        });
    };

    w.copyArpuJson = function () {
        copyText(lastJson, 'arpuMsg', '原始 JSON 已复制');
    };

    /* ---------------- 2. 批量 ARPU（局部行更新，不丢失展开态） ---------------- */
    function batchRowCells(item) {
        var statusHtml = item.ok
            ? '<span class="badge badge-ok">正常</span>'
            : (item.pending ? '<span class="badge">查询中</span>' : '<span class="badge badge-bad">' + escapeHtml(item.status || '失败') + '</span>');
        return '<td class="arpu-number">' + escapeHtml(item.phone) + '</td>' +
            '<td class="arpu-number">' + escapeHtml(numberText(item.avg3)) + '</td>' +
            '<td class="arpu-number">' + escapeHtml(numberText(item.avg6)) + '</td>' +
            '<td>' + statusHtml + '</td>';
    }

    function batchDetailHtml(item) {
        var monthsHtml = (item.months || []).map(function (m) {
            var parsed = numeric(m.arpu);
            return '<div class="arpu-batch-month"><span>' + escapeHtml(m.month) + '</span><strong>' +
                escapeHtml(parsed === null ? '—' : parsed.toFixed(2)) + '</strong></div>';
        }).join('');
        return '<td colspan="4">' + (monthsHtml ? '<div class="arpu-batch-months">' + monthsHtml + '</div>' : '<span class="meta">无月度明细</span>') + '</td>';
    }

    function updateBatchRow(index) {
        var item = batchRows[index];
        var row = byId('arpuBatchRow-' + index);
        var det = byId('arpuBatchDet-' + index);
        if (row) row.innerHTML = batchRowCells(item);
        if (det) det.innerHTML = batchDetailHtml(item);
    }

    w.runArpuBatch = function () {
        var raw = (byId('arpuBatchInput').value || '').split(/[\s,，;；、]+/).map(function (s) {
            return s.trim();
        }).filter(Boolean);
        var uniq = [];
        var seen = {};
        var invalidCount = 0;
        raw.forEach(function (n) {
            if (!validPhone(n)) {
                invalidCount++;
                return;
            }
            if (!seen[n]) {
                seen[n] = true;
                uniq.push(n);
            }
        });
        var phones = uniq.slice(0, 30);
        if (!phones.length) {
            return Admin.msg('arpuBatchMsg', '请输入至少 1 个有效 11 位手机号', false);
        }

        var btn = byId('arpuBatchButton');
        var exp = byId('arpuBatchExport');
        btn.disabled = true;
        exp.disabled = true;
        batchRows = phones.map(function (p) {
            return {phone: p, avg3: null, avg6: null, months: [], ok: false, pending: true, status: '查询中'};
        });
        byId('arpuBatchResult').hidden = false;
        byId('arpuBatchBody').innerHTML = batchRows.map(function (item, idx) {
            return '<tr class="arpu-batch-row" id="arpuBatchRow-' + idx + '" data-batch-idx="' + idx + '">' + batchRowCells(item) + '</tr>' +
                '<tr class="arpu-batch-detail" id="arpuBatchDet-' + idx + '" hidden>' + batchDetailHtml(item) + '</tr>';
        }).join('');
        byId('arpuBatchProgress').textContent = '0 / ' + phones.length;
        Admin.msg('arpuBatchMsg', '正在批量查询（2 路并发）…');

        var next = 0;
        var done = 0;
        function worker() {
            if (next >= phones.length) return Promise.resolve();
            var idx = next++;
            return Admin.post('/arpu/check', {phoneNo: phones[idx]}).then(function (data) {
                if (data.code === 0) {
                    var calc = data.calculated || {};
                    var list = (data.data && Array.isArray(data.data.arpu)) ? data.data.arpu.slice(1) : [];
                    batchRows[idx] = {phone: phones[idx], avg3: calc.average3, avg6: calc.average6, months: list, ok: true, pending: false, status: '正常'};
                } else {
                    batchRows[idx] = {phone: phones[idx], avg3: null, avg6: null, months: [], ok: false, pending: false, status: data.msg || '查询失败'};
                }
            }).catch(function () {
                batchRows[idx] = {phone: phones[idx], avg3: null, avg6: null, months: [], ok: false, pending: false, status: '网络异常'};
            }).then(function () {
                done++;
                byId('arpuBatchProgress').textContent = done + ' / ' + phones.length;
                updateBatchRow(idx);
                return worker();
            });
        }

        var workers = [];
        for (var c = 0; c < Math.min(2, phones.length); c++) workers.push(worker());
        Promise.all(workers).then(function () {
            btn.disabled = false;
            exp.disabled = false;
            var note = '批量查询完成，共 ' + phones.length + ' 个号码';
            if (invalidCount > 0) note += '（已跳过 ' + invalidCount + ' 个无效格式）';
            Admin.msg('arpuBatchMsg', note, true);
        });
    };

    w.exportArpuBatchCsv = function () {
        if (!batchRows.length) return;
        var monthHeaders = [];
        for (var i = 0; i < batchRows.length; i++) {
            if (batchRows[i].months && batchRows[i].months.length) {
                monthHeaders = batchRows[i].months.map(function (m) { return m.month; });
                break;
            }
        }
        var header = ['手机号', '近3月均值', '近6月均值'].concat(monthHeaders).concat(['状态']);
        var lines = [header.join(',')];
        batchRows.forEach(function (r) {
            var cols = [r.phone, r.avg3 == null ? '' : r.avg3, r.avg6 == null ? '' : r.avg6];
            monthHeaders.forEach(function (mh, idx) {
                var m = r.months && r.months[idx];
                var v = m ? numeric(m.arpu) : null;
                cols.push(v === null ? '' : v.toFixed(2));
            });
            cols.push('"' + String(r.status || '').replace(/"/g, '""') + '"');
            lines.push(cols.join(','));
        });
        var blob = new Blob(['\uFEFF' + lines.join('\r\n')], {type: 'text/csv;charset=utf-8;'});
        var url = URL.createObjectURL(blob);
        var a = document.createElement('a');
        a.href = url;
        a.download = 'arpu_batch_' + new Date().toISOString().slice(0, 10) + '.csv';
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    };

    /* ---------------- 3. 活动资格查询 + 自动轮询监控 ---------------- */
    function renderEligibility(res) {
        var data = res.data || {};
        var box = byId('eligResult');
        var eligible = !!data.eligible;
        var actionBtn = eligible && data.applyUrl
            ? '<a class="btn tool-primary" href="' + escapeHtml(data.applyUrl) + '" target="_blank" rel="noopener">前往官方办理 ↗</a>'
            : '<button class="btn" type="button" onclick="addCurrentToPoll()">加入半月轮询汇总</button>';
        var banner = '<div class="arpu-elig-banner' + (eligible ? '' : ' is-bad') + '"><div>' +
            '<h3>' + (eligible ? '✅ 符合办理条件：' : '🚫 暂不可办理：') + escapeHtml(data.bizName || '') + '</h3>' +
            '<p>' + escapeHtml(data.reason || '') + '</p></div>' + actionBtn + '</div>';
        var plans = Array.isArray(data.plans) ? data.plans : [];
        var plansHtml = '';
        if (plans.length) {
            plansHtml = '<section class="card tool-card"><div class="tool-card-head">' +
                '<div class="tool-card-title"><span class="tool-card-icon tool-card-icon-soft">▦</span><div><h2>可选档位与规则</h2><p>正式办理须由机主本人完成官方短信验证。</p></div></div>' +
                '</div>' + plans.map(function (pl) {
                    var msg = (pl && pl.MESSAGE) ? String(pl.MESSAGE) : '';
                    return '<div class="arpu-plan-item"><div class="arpu-plan-head">' +
                        '<strong>' + escapeHtml((pl && (pl.WARE_PLAN_NAME || pl.DESC)) || '可选档位') + '</strong>' +
                        '<span class="arpu-plan-price">' + (pl && pl.PRICE ? '月费 ' + escapeHtml(pl.PRICE) + ' 元' : '详见规则') + '</span></div>' +
                        (msg ? '<div class="arpu-plan-rule">' + escapeHtml(msg) + '</div>' : '') + '</div>';
                }).join('') + '</section>';
        }
        box.innerHTML = banner + plansHtml;
        box.hidden = false;
    }

    w.checkEligibility = function () {
        runPhoneQuery({
            phoneId: 'eligPhone',
            buttonId: 'eligQueryButton',
            msgId: 'eligMsg',
            resultId: 'eligResult',
            path: '/arpu/eligibility',
            loadingText: '正在查询活动资格…',
            doneText: '资格查询完成。',
            buildPayload: function (phone) {
                return {phoneNo: phone, bizKey: byId('eligBiz').value};
            },
            onSuccess: renderEligibility
        });
    };

    function renderPolls(tasks, mailConfigured) {
        byId('arpuPollMeta').textContent = mailConfigured
            ? '邮件已就绪；仅每月 1 日、15 日 09:00 发送一封汇总邮件（成功失败均包含），其余时间不发。'
            : '提示：服务端默认邮件尚未完整配置（需配置 MAIL_HOST / MAIL_USERNAME / REPORT_RECIPIENT），可先登记任务。';
        var list = Array.isArray(tasks) ? tasks : [];
        byId('arpuPollBody').innerHTML = list.length ? list.map(function (t) {
            var badge = t.active ? '<span class="badge badge-ok">监控中</span>' : '<span class="badge badge-bad">已暂停</span>';
            return '<tr><td class="arpu-number">' + escapeHtml(t.phoneNo) + '</td>' +
                '<td>' + escapeHtml(t.bizName || t.bizKey) + '</td>' +
                '<td>' + badge + '</td>' +
                '<td>' + escapeHtml(t.lastCheckedAt || '未检测') + '</td>' +
                '<td>' + escapeHtml(t.lastReason || '—') + '</td>' +
                '<td><button class="btn btn-ghost btn-sm" type="button" data-del-poll="' + escapeHtml(t.phoneNo) + '|' + escapeHtml(t.bizKey) + '">删除</button></td></tr>';
        }).join('') : '<tr><td colspan="6">暂无轮询任务</td></tr>';
    }

    w.loadArpuPolls = function () {
        Admin.get('/arpu/poll').then(function (res) {
            if (res.code !== 0) return Admin.msg('arpuPollMsg', res.msg || '加载轮询列表失败', false);
            renderPolls(res.tasks, res.mailConfigured);
        });
    };

    w.addCurrentToPoll = function () {
        var phone = byId('eligPhone').value.trim();
        if (!validPhone(phone)) return Admin.msg('arpuPollMsg', '请先输入 11 位有效手机号', false);
        var bizKey = byId('eligBiz').value;
        var email = byId('pollEmail').value.trim();
        Admin.post('/arpu/poll', {phoneNo: phone, bizKey: bizKey, email: email}).then(function (res) {
            if (res.code !== 0) return Admin.msg('arpuPollMsg', res.msg || '添加失败', false);
            Admin.msg('arpuPollMsg', '已将 ' + phone + ' 加入自动轮询', true);
            w.loadArpuPolls();
        });
    };

    w.runArpuPollsNow = function () {
        var btn = byId('arpuPollRunBtn');
        btn.disabled = true;
        Admin.msg('arpuPollMsg', '正在执行轮询检测…');
        Admin.post('/arpu/poll/run', {}).then(function (res) {
            if (res.code !== 0) return Admin.msg('arpuPollMsg', res.msg || '检测失败', false);
            var s = res.summary || {};
            renderPolls(s.tasks, s.mailConfigured);
            Admin.msg('arpuPollMsg', '检测完成：共检测 ' + (s.checked || 0) + ' 个，命中 ' + (s.matched || 0) + ' 个，已发邮件 ' + (s.notified || 0) + ' 封。', true);
        }).finally(function () {
            btn.disabled = false;
        });
    };

    /* ---------------- 4. 业务大全 ---------------- */
    function renderActivities(items) {
        byId('arpuActCount').textContent = '共 ' + items.length + ' 项';
        byId('arpuActGrid').innerHTML = items.length ? items.map(function (a) {
            var foot = '';
            if (a.link) foot += '<a class="arpu-act-link" href="' + escapeHtml(a.link) + '" target="_blank" rel="noopener">前往办理 ↗</a>';
            if (a.sms) foot += '<button class="arpu-act-link" type="button" data-copy-sms="' + escapeHtml(a.sms) + '">复制指令 ' + escapeHtml(a.sms) + '</button>';
            return '<div class="arpu-act-card"><div><div class="arpu-act-title">' + escapeHtml(a.title || '') + '</div>' +
                '<div class="arpu-act-desc">' + escapeHtml(a.desc || '') + '</div></div>' +
                (foot ? '<div class="arpu-act-foot">' + foot + '</div>' : '') + '</div>';
        }).join('') : '<div class="meta">未匹配到相关活动</div>';
    }

    function loadArpuActivities() {
        Admin.get('/arpu/activities').then(function (res) {
            if (res.code !== 0) {
                byId('arpuActMeta').textContent = res.msg || '活动清单加载失败';
                return;
            }
            var data = res.data || {};
            activitiesCache = Array.isArray(data.items) ? data.items : [];
            if (data.updated) {
                byId('arpuActMeta').textContent = '本地配置清单（更新于 ' + data.updated + '），支持筛选、跳转官方办理或复制短信码。';
            }
            renderActivities(activitiesCache);
        }).catch(function () {
            byId('arpuActMeta').textContent = '活动清单加载失败';
        });
    }

    w.filterArpuActivities = function () {
        if (!activitiesCache) return;
        var kw = (byId('arpuActSearch').value || '').trim().toLowerCase();
        if (!kw) return renderActivities(activitiesCache);
        renderActivities(activitiesCache.filter(function (a) {
            return ((a.title || '') + ' ' + (a.desc || '') + ' ' + (a.sms || '')).toLowerCase().indexOf(kw) >= 0;
        }));
    };

    /* ---------------- 事件绑定 ---------------- */
    byId('arpuPhone').addEventListener('keydown', function (event) {
        if (event.key === 'Enter') w.checkArpu();
    });
    byId('eligPhone').addEventListener('keydown', function (event) {
        if (event.key === 'Enter') w.checkEligibility();
    });
    byId('arpuBatchBody').addEventListener('click', function (event) {
        var row = event.target.closest('tr.arpu-batch-row');
        if (!row) return;
        var det = byId('arpuBatchDet-' + row.getAttribute('data-batch-idx'));
        if (det) det.hidden = !det.hidden;
    });
    byId('arpuPollBody').addEventListener('click', function (event) {
        var btn = event.target.closest('[data-del-poll]');
        if (!btn) return;
        var parts = btn.getAttribute('data-del-poll').split('|');
        Admin.post('/arpu/poll/delete', {phoneNo: parts[0], bizKey: parts[1]}).then(function (res) {
            if (res.code !== 0) return Admin.msg('arpuPollMsg', res.msg || '删除失败', false);
            Admin.msg('arpuPollMsg', '已删除轮询任务', true);
            w.loadArpuPolls();
        });
    });
    byId('arpuActGrid').addEventListener('click', function (event) {
        var btn = event.target.closest('[data-copy-sms]');
        if (!btn) return;
        var sms = btn.getAttribute('data-copy-sms');
        copyText(sms);
        btn.textContent = '已复制 ' + sms;
        setTimeout(function () { btn.textContent = '复制指令 ' + sms; }, 1500);
    });
})(window);
