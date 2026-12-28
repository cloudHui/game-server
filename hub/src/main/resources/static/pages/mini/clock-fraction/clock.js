/** 互动认时钟模块 */
window.CfClock = (function () {
    'use strict';

    var canvas, ctx, elMode, elLevel, elPrompt, elDigital, elScore, elFeedback, elChoices, elAdjust, elSubmit;
    var curMin = 180, targetMin = 210, score = 0;

    function fmt(total) {
        var m = ((total % 720) + 720) % 720, h = Math.floor(m / 60) || 12;
        return String(h).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0');
    }

    function randTime(lv) {
        var h = Math.floor(Math.random() * 12), m = 0;
        if (lv === 'half') m = Math.random() < 0.5 ? 0 : 30;
        else if (lv === 'five') m = Math.floor(Math.random() * 12) * 5;
        else if (lv === 'one') m = Math.floor(Math.random() * 60);
        return h * 60 + m;
    }

    function draw(total) {
        var w = canvas.width, cx = w / 2, cy = w / 2, r = w * 0.44;
        ctx.clearRect(0, 0, w, w);
        ctx.beginPath(); ctx.arc(cx, cy, r + 8, 0, Math.PI * 2); ctx.fillStyle = '#0284c7'; ctx.fill();
        ctx.beginPath(); ctx.arc(cx, cy, r, 0, Math.PI * 2); ctx.fillStyle = '#fff'; ctx.fill();
        for (var i = 0; i < 60; i++) {
            var a = (i * Math.PI) / 30 - Math.PI / 2, hr = i % 5 === 0;
            ctx.beginPath();
            ctx.moveTo(cx + Math.cos(a) * (r - (hr ? 14 : 7)), cy + Math.sin(a) * (r - (hr ? 14 : 7)));
            ctx.lineTo(cx + Math.cos(a) * (r - 3), cy + Math.sin(a) * (r - 3));
            ctx.strokeStyle = hr ? '#0f172a' : '#94a3b8'; ctx.lineWidth = hr ? 3 : 1.5; ctx.stroke();
        }
        ctx.fillStyle = '#0f172a'; ctx.font = 'bold 22px sans-serif'; ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
        for (var h = 1; h <= 12; h++) {
            var ha = (h * Math.PI) / 6 - Math.PI / 2;
            ctx.fillText(String(h), cx + Math.cos(ha) * (r - 32), cy + Math.sin(ha) * (r - 32));
        }
        var m = ((total % 720) + 720) % 720;
        var hAng = ((m / 60) * Math.PI) / 6 - Math.PI / 2, mAng = ((m % 60) * Math.PI) / 30 - Math.PI / 2;
        ctx.lineCap = 'round';
        ctx.strokeStyle = '#ef4444'; ctx.lineWidth = 9;
        ctx.beginPath(); ctx.moveTo(cx, cy); ctx.lineTo(cx + Math.cos(hAng) * r * 0.52, cy + Math.sin(hAng) * r * 0.52); ctx.stroke();
        ctx.strokeStyle = '#2563eb'; ctx.lineWidth = 6;
        ctx.beginPath(); ctx.moveTo(cx, cy); ctx.lineTo(cx + Math.cos(mAng) * r * 0.76, cy + Math.sin(mAng) * r * 0.76); ctx.stroke();
        ctx.beginPath(); ctx.arc(cx, cy, 8, 0, Math.PI * 2); ctx.fillStyle = '#0f172a'; ctx.fill();
    }

    function nextQ() {
        var mode = elMode.value, lv = elLevel.value;
        elChoices.hidden = mode !== 'read'; elAdjust.hidden = mode === 'read';
        elSubmit.hidden = mode !== 'quiz'; elDigital.hidden = mode === 'read';
        if (mode === 'free') {
            elPrompt.textContent = '自由探索：红针是时针，蓝针是分针';
            elFeedback.textContent = '拨动指针观察数字时间变化！';
            elDigital.textContent = fmt(curMin); draw(curMin); return;
        }
        targetMin = randTime(lv);
        if (mode === 'quiz') {
            curMin = 0; elPrompt.textContent = '请拨出时间：' + fmt(targetMin);
            elDigital.textContent = fmt(curMin); elFeedback.textContent = '拖动表盘分针或点按钮调整'; draw(curMin);
        } else {
            curMin = targetMin; elPrompt.textContent = '看看表盘，现在是几点几分？';
            elFeedback.textContent = '从下方选出正确答案'; draw(curMin);
            var opts = [targetMin];
            while (opts.length < 4) { var cand = randTime(lv); if (opts.indexOf(cand) < 0) opts.push(cand); }
            opts = MiniKit.shuffle(opts);
            elChoices.innerHTML = '';
            opts.forEach(function (val) {
                var btn = document.createElement('button'); btn.type = 'button'; btn.className = 'choice-btn'; btn.textContent = fmt(val);
                btn.onclick = function () {
                    if (val === targetMin) {
                        score++; elScore.textContent = String(score); elFeedback.textContent = '🎉 答对了！就是 ' + fmt(targetMin);
                        MiniSound.pop();
                        if (score % 5 === 0 && window.MiniCelebrate) MiniCelebrate.play({ tone: 'success', title: '认时钟小能手！', note: '已答对 ' + score + ' 题' });
                        setTimeout(nextQ, 900);
                    } else elFeedback.textContent = '再仔细看看红时针和蓝分针指在哪里哦！';
                };
                elChoices.appendChild(btn);
            });
        }
    }

    function init() {
        canvas = document.getElementById('clockCanvas'); ctx = canvas.getContext('2d');
        elMode = document.getElementById('clockMode'); elLevel = document.getElementById('clockLevel');
        elPrompt = document.getElementById('clockPrompt'); elDigital = document.getElementById('clockDigital');
        elScore = document.getElementById('clockScore'); elFeedback = document.getElementById('clockFeedback');
        elChoices = document.getElementById('clockChoices'); elAdjust = document.getElementById('clockAdjust');
        elSubmit = document.getElementById('clockSubmitRow');

        var drag = false, lastM = 0;
        function angMin(e) {
            var r = canvas.getBoundingClientRect();
            var deg = (Math.atan2(e.clientY - (r.top + r.height / 2), e.clientX - (r.left + r.width / 2)) * 180) / Math.PI + 90;
            return Math.round(((deg + 360) % 360) / 6) % 60;
        }
        canvas.onpointerdown = function (e) { if (elMode.value !== 'read') { drag = true; lastM = curMin % 60; if (canvas.setPointerCapture) canvas.setPointerCapture(e.pointerId); } };
        canvas.onpointermove = function (e) {
            if (!drag) return;
            var nm = angMin(e), diff = nm - lastM;
            if (diff > 30) diff -= 60; else if (diff < -30) diff += 60;
            curMin = ((curMin + diff) % 720 + 720) % 720; lastM = nm;
            elDigital.textContent = fmt(curMin); draw(curMin);
        };
        canvas.onpointerup = function () { drag = false; };

        document.querySelectorAll('.adj-btn').forEach(function (b) {
            b.onclick = function () { curMin = ((curMin + parseInt(b.getAttribute('data-d'), 10)) % 720 + 720) % 720; elDigital.textContent = fmt(curMin); draw(curMin); };
        });
        document.getElementById('clockCheck').onclick = function () {
            if (curMin === targetMin) {
                score++; elScore.textContent = String(score); elFeedback.textContent = '🎉 拨得完全准确！'; MiniSound.pop();
                if (score % 5 === 0 && window.MiniCelebrate) MiniCelebrate.play({ tone: 'success', title: '时间小达人！', note: '已答对 ' + score + ' 题' });
                setTimeout(nextQ, 900);
            } else elFeedback.textContent = '现在是 ' + fmt(curMin) + '，目标是 ' + fmt(targetMin) + '，再调一调！';
        };
        document.getElementById('clockNext').onclick = nextQ;
        elMode.onchange = nextQ; elLevel.onchange = nextQ;
        nextQ();
    }

    return { init: init };
})();
