// Adapted from March7thAssistant Android webcloud/bridge.js (GPL-3.0).
(function () {
  if (window.nahida) return;
  const heldKeys = new Map();
  const assignObj = Object.assign;
  const makeError = (_,name,message) => new Error(message);
  function getDoc() {
    return typeof document !== 'undefined' ? document : null;
  }

  function queryOne(selector, root) {
    var target = root || getDoc();
    if (!target || typeof target.querySelector !== 'function') {
      return null;
    }
    try {
      return target.querySelector(selector);
    } catch (e) {
      return null;
    }
  }

  function queryAll(selector, root) {
    var target = root || getDoc();
    var list;
    if (!target || typeof target.querySelectorAll !== 'function') {
      return [];
    }
    try {
      list = target.querySelectorAll(selector);
      return list ? Array.prototype.slice.call(list) : [];
    } catch (e) {
      return [];
    }
  }

  function isVisible(el) {
    var rects, cs;
    if (!el) {
      return false;
    }
    if (el.isConnected === false) {
      return false;
    }
    if (typeof el.getClientRects === 'function') {
      rects = el.getClientRects();
      if (!rects || !rects.length) {
        return false;
      }
    }
    if (typeof window.getComputedStyle === 'function') {
      try {
        cs = window.getComputedStyle(el);
        if (cs) {
          if (cs.display === 'none' || cs.visibility === 'hidden' || cs.visibility === 'collapse') {
            return false;
          }
        }
      } catch (e) {
        // Ignore computed style errors on detached or mock nodes.
      }
    }
    if (el.style) {
      if (el.style.display === 'none' || el.style.visibility === 'hidden' || el.style.visibility === 'collapse') {
        return false;
      }
    }
    return true;
  }

  function logicalToClient(layer, x, y) {
    var nx = Number(x);
    var ny = Number(y);
    var rect, left, top;
    if (!Number.isFinite(nx) || !Number.isFinite(ny) || nx < 0 || nx > 1920 || ny < 0 || ny > 1080) {
      throw makeError('invalid_argument', 'coordinates', 'Coordinates must be inside the logical 1920x1080 game frame');
    }
    rect = layer.getBoundingClientRect();
    left = typeof rect.left === 'number' ? rect.left : (typeof rect.x === 'number' ? rect.x : 0);
    top = typeof rect.top === 'number' ? rect.top : (typeof rect.y === 'number' ? rect.y : 0);
    return {
      clientX: left + nx * rect.width / 1920,
      clientY: top + ny * rect.height / 1080
    };
  }

  function dispatchMouse(layer, type, point, extra) {
    var mods = {
      shiftKey: Boolean(extra && extra.shiftKey) || heldKeys.has('ShiftLeft') || heldKeys.has('ShiftRight'),
      ctrlKey: Boolean(extra && extra.ctrlKey) || heldKeys.has('ControlLeft') || heldKeys.has('ControlRight'),
      altKey: Boolean(extra && extra.altKey) || heldKeys.has('AltLeft') || heldKeys.has('AltRight')
    };
    var init = assignObj(
      { view: window, bubbles: true, cancelable: true },
      point || {},
      extra || {},
      mods
    );
    var ev = new MouseEvent(type, init);
    if (extra && typeof extra.movementX === 'number' && ev.movementX !== extra.movementX) {
      try {
        Object.defineProperty(ev, 'movementX', { value: extra.movementX });
      } catch (e) {
        // Ignore if non-configurable.
      }
    }
    if (extra && typeof extra.movementY === 'number' && ev.movementY !== extra.movementY) {
      try {
        Object.defineProperty(ev, 'movementY', { value: extra.movementY });
      } catch (e) {
        // Ignore if non-configurable.
      }
    }
    return layer.dispatchEvent(ev);
  }

  function createKeyboardEvent(type, info, repeat) {
    var code = info[1];
    var location = 0;
    if (code.slice(-4) === 'Left') {
      location = 1;
    } else if (code.slice(-5) === 'Right') {
      location = 2;
    }
    var ev = new KeyboardEvent(type, {
      key: info[0],
      code: code,
      keyCode: info[2],
      which: info[2],
      location: location,
      bubbles: true,
      cancelable: true,
      repeat: Boolean(repeat),
      shiftKey: heldKeys.has('ShiftLeft') || heldKeys.has('ShiftRight'),
      ctrlKey: heldKeys.has('ControlLeft') || heldKeys.has('ControlRight'),
      altKey: heldKeys.has('AltLeft') || heldKeys.has('AltRight')
    });
    if (ev.keyCode !== info[2]) {
      try {
        Object.defineProperty(ev, 'keyCode', { value: info[2] });
      } catch (e) {
        // Ignore on strict platforms.
      }
    }
    if (ev.which !== info[2]) {
      try {
        Object.defineProperty(ev, 'which', { value: info[2] });
      } catch (e) {
        // Ignore on strict platforms.
      }
    }
    return ev;
  }

  const allowed = ['ys.mihoyo.com','cg.163.com','cg.163.net','cg-m.163.com'];
  const isOfficial = location.hostname === allowed[0];
  const desktop = !/Android|Mobile/i.test(navigator.userAgent);
  const heldMouse = new Set();
  function geometry() {
    const vv=window.visualViewport;
    return vv && vv.width>0 && vv.height>0
      ? [vv.offsetLeft||0,vv.offsetTop||0,vv.width,vv.height] : [0,0,innerWidth,innerHeight];
  }
  function source() {
    if (location.protocol !== 'https:' || !allowed.includes(location.hostname) || document.hidden) return null;
    const [x,y,w,h]=geometry();
    let best=null, score=0;
    for (const el of queryAll('video,canvas')) {
      if (!isVisible(el) || typeof el.getBoundingClientRect !== 'function') continue;
      if (el.tagName === 'VIDEO' && (el.paused || el.ended || el.readyState < 2)) continue;
      const r=el.getBoundingClientRect(), aspect=(el.videoWidth||el.width)/(el.videoHeight||el.height);
      if (!(aspect>1.1 && aspect<3.2)) continue;
      const visibleW=Math.min(x+w,r.left+r.width)-Math.max(x,r.left);
      const visibleH=Math.min(y+h,r.top+r.height)-Math.max(y,r.top);
      if (visibleW<=0 || visibleH<=0 || visibleW*visibleH < w*h*.035) continue;
      const rank=(el.srcObject ? 3*w*h : 0) + visibleW*visibleH*(el.tagName==='VIDEO' ? 2 : 1);
      if (rank>score) { score=rank; best=el; }
    }
    return best;
  }
  function clientBox(s) {
    const r=s.getBoundingClientRect(), aspect=(s.videoWidth||s.width)/(s.videoHeight||s.height);
    const w=Math.min(r.width,r.height*aspect), h=w/aspect;
    return {left:r.left+(r.width-w)/2,top:r.top+(r.height-h)/2,width:w,height:h};
  }
  function viewport() {
    const s=source();
    if (!s) return null;
    const r=clientBox(s), [x,y,w,h]=geometry();
    return [(r.left-x)/w,(r.top-y)/h,r.width/w,r.height/h];
  }
  function fitPlayer() {
    const s=source();
    if (!s) return false;
    if(typeof s.scrollIntoView==='function')s.scrollIntoView({block:'center',inline:'center',behavior:'instant'});
    return true;
  }
  function keyboard(k) {
    const special={ctrl:['Control','ControlLeft',17],space:[' ','Space',32],shift:['Shift','ShiftLeft',16],escape:['Escape','Escape',27],f1:['F1','F1',112],f4:['F4','F4',115]};
    if (special[k]) return special[k];
    if(!/^[a-z1-4]$/.test(k)) throw Error('key');
    return [k, (/\d/.test(k)?'Digit':'Key')+k.toUpperCase(),k.toUpperCase().charCodeAt(0)];
  }
  function send(kind,k,x=.5,y=.5) {
    if (!desktop) return false;
    const up = kind === 'up';
    const s=source();
    if (!s && !up) return false;
    const mouse=['mouse','middle','right'].includes(k), button=k==='mouse'?'left':k, sdk=isOfficial && window.__ysInputInject;
    const info = mouse ? null : keyboard(k);
    const addr = mouse ? heldMouse : heldKeys;
    const id = mouse ? k : info[1];
    if (sdk) {
      try {
        if (mouse) sdk[up?'mouseUp':'mouseDown'](button,x,y);
        else sdk[up?'keyUp':'keyDown'](info[1]);
        if (up) addr.delete(id); else if(mouse) addr.add(id); else addr.set(id,k);
        return true;
      } catch (_) { /* Web client changed, fall back to DOM events. */ }
    }
    if (!s) return false;
    const point=logicalToClient({getBoundingClientRect:()=>clientBox(s)},x*1920,y*1080);
    const layer=typeof document.elementFromPoint==='function' && document.elementFromPoint(point.clientX,point.clientY) || s;
    if(mouse) {
      const mask = k==='middle'?4:k==='right'?2:1;
      dispatchMouse(layer,'mousemove',point,{buttons:up?mask:0});
      dispatchMouse(layer,up?'mouseup':'mousedown',point,{button:k==='middle'?1:k==='right'?2:0,buttons:up?0:mask});
      if(up) heldMouse.delete(id); else heldMouse.add(id);
    } else {
      if(up) heldKeys.delete(id); else heldKeys.set(id,k);
      if(typeof layer.focus==='function') layer.focus({preventScroll:true});
      layer.dispatchEvent(createKeyboardEvent(up?'keyup':'keydown',info,false));
    }
    return true;
  }
  function look(dx,dy,x=.5,y=.5) {
    if(!desktop || !source() || !Number.isFinite(dx) || !Number.isFinite(dy)) return false;
    if(isOfficial) {
      try { window.__ysInputInject.mouseMove(dx,dy,x,y); return true; } catch (_) {}
    }
    const bounds=clientBox(source());
    const clientX=bounds.left+bounds.width*x,clientY=bounds.top+bounds.height*y;
    const layer=typeof document.elementFromPoint==='function'&&document.elementFromPoint(clientX,clientY)||source();
    dispatchMouse(layer,'mousemove',{clientX,clientY},{movementX:dx,movementY:dy,buttons:heldMouse.has('mouse')?1:0});
    return true;
  }
  function stop() {
    for(const key of Array.from(heldKeys.values())) { try {send('up',key)} catch (_) {} }
    for(const k of Array.from(heldMouse)) { try {send('up',k)} catch (_) {} }
    heldKeys.clear(); heldMouse.clear();
    if (desktop && isOfficial) { try {window.__ysInputInject.releaseAll()} catch (_) {} }
  }
  if(typeof window.addEventListener==='function') window.addEventListener('pagehide',stop);
  window.nahida = { viewport, stop, send, look, fitPlayer };
})();
