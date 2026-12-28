/** 家庭相册与本地图片加载助手（裁剪居中正方形供拼图切片） */
window.JigsawPhoto = (function () {
    'use strict';

    function cropSquare(imgSrc, done, fail) {
        var img = new Image();
        img.crossOrigin = 'anonymous';
        img.onload = function () {
            var side = Math.min(img.naturalWidth || img.width, img.naturalHeight || img.height);
            var sx = Math.floor(((img.naturalWidth || img.width) - side) / 2);
            var sy = Math.floor(((img.naturalHeight || img.height) - side) / 2);
            var c = document.createElement('canvas');
            c.width = 480;
            c.height = 480;
            c.getContext('2d').drawImage(img, sx, sy, side, side, 0, 0, 480, 480);
            done(c.toDataURL('image/jpeg', 0.9));
        };
        img.onerror = function () { if (fail) fail('图片加载失败'); };
        img.src = imgSrc;
    }

    function loadAlbumList(onList, onError) {
        var token = MiniKit.get('sessionId');
        if (!token) {
            onError('未登录家庭账号，可使用内置图画或本地图片');
            return;
        }
        fetch(appUrl('/api/photos?page=1&pageSize=18'), {
            headers: { 'X-Session-Token': token }
        }).then(function (r) {
            if (!r.ok) throw new Error('相册读取失败');
            return r.json();
        }).then(function (data) {
            var items = data.items || [];
            if (!items.length) {
                onError('家庭相册里还没有照片，先选一张内置图画吧');
                return;
            }
            var enc = encodeURIComponent(token);
            onList(items.map(function (p) {
                return {
                    name: p.displayName || '相册照片',
                    thumb: appUrl(p.thumbnailUrl) + '?sessionId=' + enc
                };
            }));
        }).catch(function (e) {
            onError(e.message || '相册加载失败');
        });
    }

    return { cropSquare: cropSquare, loadAlbumList: loadAlbumList };
})();
