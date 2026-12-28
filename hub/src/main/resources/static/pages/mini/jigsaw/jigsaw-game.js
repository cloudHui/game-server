/**
 * 家庭照片拼图主逻辑（支持内置图画 / 家庭相册 / 本地照片）
 * 切片交互参考 xc2f/PuzzleLite。
 */
(function () {
    'use strict';

    MiniKit.back('backLink');

    var elGrid = document.getElementById('puzzleGrid');
    var elPreview = document.getElementById('previewImg');
    var elStep = document.getElementById('stepNum');
    var elTime = document.getElementById('timeText');
    var elTip = document.getElementById('statusTip');
    var elGridSel = document.getElementById('gridSelect');
    var elArtSel = document.getElementById('artSelect');
    var elAlbumStrip = document.getElementById('albumStrip');

    var size = 3;
    var imgUrl = '';
    var order = [];
    var pick = -1;
    var steps = 0;
    var secs = 0;
    var timer = null;
    var won = false;

    function startPuzzle(url) {
        if (url) imgUrl = url;
        size = parseInt(elGridSel.value, 10) || 3;
        var total = size * size;
        order = [];
        for (var i = 0; i < total; i++) order.push(i);

        // 洗牌并保证不是已还原状态
        do { order = MiniKit.shuffle(order); } while (isSolved());

        pick = -1;
        steps = 0;
        secs = 0;
        won = false;
        elPreview.src = imgUrl;
        elPreview.hidden = true;
        elStep.textContent = '0';
        elTime.textContent = '00:00';
        elTip.textContent = '点击两块拼图即可互换位置，加油还原完整画面！';

        if (timer) clearInterval(timer);
        timer = setInterval(function () {
            if (!won) { secs++; elTime.textContent = MiniKit.fmtTime(secs); }
        }, 1000);
        render();
    }

    function isSolved() {
        for (var i = 0; i < order.length; i++) {
            if (order[i] !== i) return false;
        }
        return true;
    }

    function clickTile(pos) {
        if (won) return;
        if (pick < 0) {
            pick = pos;
            MiniSound.beep(480, 0.05);
            render();
            return;
        }
        if (pick === pos) {
            pick = -1;
            render();
            return;
        }
        var t = order[pick];
        order[pick] = order[pos];
        order[pos] = t;
        pick = -1;
        steps++;
        elStep.textContent = String(steps);
        MiniSound.pop();

        if (isSolved()) {
            won = true;
            if (timer) clearInterval(timer);
            MiniSound.win();
            elTip.textContent = '🎉 拼图完成！共 ' + steps + ' 步，用时 ' + MiniKit.fmtTime(secs);
            if (window.MiniCelebrate) {
                MiniCelebrate.play({ tone: 'milestone', title: '拼图通关！', note: size + '×' + size + ' · ' + steps + ' 步' });
            }
        }
        render();
    }

    function render() {
        elGrid.style.gridTemplateColumns = 'repeat(' + size + ', 1fr)';
        elGrid.innerHTML = '';
        var pct = size > 1 ? 100 / (size - 1) : 0;
        order.forEach(function (pieceId, pos) {
            var row = Math.floor(pieceId / size);
            var col = pieceId % size;
            var div = document.createElement('div');
            div.className = 'tile' + (pos === pick ? ' selected' : '');
            div.style.backgroundImage = 'url("' + imgUrl + '")';
            div.style.backgroundSize = (size * 100) + '% ' + (size * 100) + '%';
            div.style.backgroundPosition = (col * pct) + '% ' + (row * pct) + '%';
            div.addEventListener('click', function () { clickTile(pos); });
            elGrid.appendChild(div);
        });
    }

    elArtSel.addEventListener('change', function () {
        startPuzzle(JigsawArt.draw(elArtSel.value));
    });
    elGridSel.addEventListener('change', function () { startPuzzle(); });
    document.getElementById('btnShuffle').addEventListener('click', function () { startPuzzle(); });

    var btnPrev = document.getElementById('btnPreview');
    btnPrev.addEventListener('click', function () {
        elPreview.hidden = !elPreview.hidden;
        btnPrev.textContent = elPreview.hidden ? '👀 看原图' : '🧩 回拼图';
    });

    document.getElementById('btnAlbum').addEventListener('click', function () {
        if (!elAlbumStrip.hidden && elAlbumStrip.children.length > 0) {
            elAlbumStrip.hidden = true;
            return;
        }
        elTip.textContent = '正在读取家庭相册…';
        JigsawPhoto.loadAlbumList(function (list) {
            elAlbumStrip.innerHTML = '';
            list.forEach(function (item) {
                var img = document.createElement('img');
                img.className = 'album-thumb';
                img.src = item.thumb;
                img.alt = item.name;
                img.title = item.name;
                img.addEventListener('click', function () {
                    JigsawPhoto.cropSquare(item.thumb, function (sq) {
                        startPuzzle(sq);
                        elAlbumStrip.hidden = true;
                    }, function (err) { elTip.textContent = err; });
                });
                elAlbumStrip.appendChild(img);
            });
            elAlbumStrip.hidden = false;
            elTip.textContent = '点选一张家庭照片马上生成拼图！';
        }, function (msg) {
            elTip.textContent = msg;
        });
    });

    document.getElementById('filePick').addEventListener('change', function (e) {
        var file = e.target.files && e.target.files[0];
        if (!file) return;
        var reader = new FileReader();
        reader.onload = function () {
            JigsawPhoto.cropSquare(reader.result, function (sq) { startPuzzle(sq); });
        };
        reader.readAsDataURL(file);
    });

    startPuzzle(JigsawArt.draw('space'));
})();
