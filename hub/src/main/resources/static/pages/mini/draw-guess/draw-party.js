/**
 * 你画我猜主逻辑：支持 /ws/party 多人实时联机房间 + 离线同屏传机猜词
 * 参考 scribble-rs/scribble.rs 同步协议思路。
 */
(function () {
    'use strict';

    MiniKit.back();

    var LOCAL_WORDS = ['太阳','月亮','彩虹','雨伞','西瓜','蛋糕','小猫','小狗','熊猫','飞机','火箭','房子','城堡','足球','钢琴','圣诞树','向日葵','雪人','蝴蝶','机器人'];
    var elNick = document.getElementById('nickInput');
    var elRoom = document.getElementById('roomInput');
    var elBadge = document.getElementById('roomBadge');
    var elBanner = document.getElementById('wordBanner');
    var elPlayers = document.getElementById('playersBox');
    var elChat = document.getElementById('chatLog');
    var elGuess = document.getElementById('guessInput');
    var elColors = document.getElementById('colors');

    elNick.value = MiniKit.get('nickname') || MiniKit.get('username') || '玩家';

    var ws = null;
    var online = false;
    var isDrawer = true;
    var localWord = '';

    var pad = DrawPad.create(document.getElementById('canvas'), function (seg) {
        if (online && ws && ws.readyState === 1 && isDrawer) {
            ws.send(JSON.stringify(Object.assign({ action: 'stroke' }, seg)));
        }
    });

    pad.COLORS.forEach(function (hex, idx) {
        var b = document.createElement('button');
        b.type = 'button';
        b.className = 'sw' + (idx === 0 ? ' active' : '');
        b.style.background = hex;
        b.onclick = function () {
            pad.setColor(hex);
            elColors.querySelectorAll('.sw').forEach(function (x) { x.classList.remove('active'); });
            b.classList.add('active');
        };
        elColors.appendChild(b);
    });

    function addLog(text, cls) {
        var div = document.createElement('div');
        div.className = 'chat-item ' + (cls || '');
        div.textContent = text;
        elChat.appendChild(div);
        elChat.scrollTop = elChat.scrollHeight;
    }

    function wsUrl() {
        var proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
        return proto + '//' + location.host + appUrl('/ws/party');
    }

    function connectOnline() {
        if (ws) { try { ws.close(); } catch (e) {} }
        online = true;
        ws = new WebSocket(wsUrl());
        ws.onopen = function () {
            ws.send(JSON.stringify({
                action: 'join',
                roomCode: elRoom.value.trim(),
                name: elNick.value.trim() || '玩家'
            }));
        };
        ws.onmessage = function (ev) {
            var msg = JSON.parse(ev.data);
            if (msg.action === 'state') {
                elBadge.textContent = '房号：' + msg.roomCode + '（第 ' + msg.round + ' 轮）';
                elRoom.value = msg.roomCode;
                isDrawer = msg.myId === msg.drawerId;
                pad.setCanDraw(isDrawer);
                elBanner.textContent = isDrawer
                    ? ('🎨 你来画：【' + msg.word + '】')
                    : ('👀 ' + msg.drawerName + ' 正在画（' + msg.wordLen + ' 个字）');
                elPlayers.innerHTML = (msg.players || []).map(function (p) {
                    return (p.drawer ? '🎨 ' : '👤 ') + p.name + '：<b>' + p.score + '分</b>' + (p.guessed ? ' ✅' : '');
                }).join(' &nbsp;|&nbsp; ');
            } else if (msg.action === 'stroke') {
                pad.drawRemote(msg);
            } else if (msg.action === 'clear') {
                pad.clear();
            } else if (msg.action === 'chat') {
                addLog(msg.name + '：' + msg.text, msg.hit ? 'hit' : '');
                if (msg.hit) MiniSound.win();
            } else if (msg.action === 'roundOver') {
                addLog('🔔 本轮结束，答案是：「' + msg.answer + '」', 'sys');
                pad.clear();
            }
        };
        ws.onclose = function () {
            if (online) addLog('连接已断开', 'sys');
        };
    }

    function startLocalWord() {
        if (ws) { try { ws.close(); } catch (e) {} ws = null; }
        online = false;
        isDrawer = true;
        pad.setCanDraw(true);
        pad.clear();
        localWord = LOCAL_WORDS[Math.floor(Math.random() * LOCAL_WORDS.length)];
        elBadge.textContent = '离线同屏猜词';
        elBanner.textContent = '🎨 题词：【' + localWord + '】（画给身边家人猜！）';
        elPlayers.textContent = '离线传机模式：一个人看词作画，家人看着屏幕直接猜或在下框输入校验';
    }

    function sendGuess() {
        var text = elGuess.value.trim();
        if (!text) return;
        elGuess.value = '';
        if (online && ws && ws.readyState === 1) {
            ws.send(JSON.stringify({ action: 'guess', text: text }));
        } else {
            var hit = text === localWord;
            addLog('猜测：' + text + (hit ? ' 🎉 猜中啦！' : ''), hit ? 'hit' : '');
            if (hit) { MiniSound.win(); startLocalWord(); }
        }
    }

    document.getElementById('btnJoin').addEventListener('click', connectOnline);
    document.getElementById('btnLocalMode').addEventListener('click', startLocalWord);
    document.getElementById('btnClear').addEventListener('click', function () {
        if (!isDrawer) return;
        pad.clear();
        if (online && ws && ws.readyState === 1) ws.send(JSON.stringify({ action: 'clear' }));
    });
    document.getElementById('btnNextWord').addEventListener('click', function () {
        if (online && ws && ws.readyState === 1) {
            ws.send(JSON.stringify({ action: 'nextRound' }));
        } else {
            startLocalWord();
        }
    });
    document.getElementById('sizeRange').addEventListener('input', function (e) { pad.setSize(parseInt(e.target.value, 10)); });
    document.getElementById('btnSend').addEventListener('click', sendGuess);
    elGuess.addEventListener('keydown', function (e) { if (e.key === 'Enter') sendGuess(); });

    startLocalWord();
})();
