(() => {
  const byId = id => document.getElementById(id);
  const input = byId('q');
  const more = byId('historyMore');
  let expanded = false;
  let history = [];
  let labels;

  function act(action, value = '') {
    if (window.RahaHome && window.RahaHome.postMessage) {
      window.RahaHome.postMessage(JSON.stringify({action, value}));
    } else {
      location.href = 'raha://' + action + '?value=' + encodeURIComponent(value);
    }
  }

  function cards(container, entries, empty) {
    const list = byId(container);
    list.textContent = '';
    if (!entries.length && empty) {
      const message = document.createElement('p');
      message.className = 'empty';
      message.textContent = empty;
      list.appendChild(message);
    }
    for (const entry of entries) {
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'card';
      button.dataset.url = entry.url;
      button.dataset.action = container === 'watch' ? 'watch' : 'open';
      if (container === 'watch') {
        const progress = entry.duration > 0 ? Math.min(100, 100 * entry.position / entry.duration) : 0;
        button.style.setProperty('--progress', progress + '%');
      }
      let host = '';
      try { host = new URL(entry.url).hostname.replace(/^www\./, ''); } catch (_) {}
      const icon = document.createElement('span');
      icon.className = 'ico';
      icon.setAttribute('aria-hidden', 'true');
      icon.textContent = container === 'watch' ? '▶' : (Array.from(host)[0] || '•').toUpperCase();
      const name = document.createElement('span');
      name.className = 'name';
      name.dir = 'auto';
      name.textContent = entry.title || host || entry.url;
      button.title = name.textContent;
      button.append(icon, name);
      list.appendChild(button);
    }
  }

  function renderHistory() {
    byId('recent').hidden = history.length === 0;
    more.hidden = history.length <= 4;
    more.setAttribute('aria-expanded', String(expanded && !more.hidden));
    more.textContent = expanded ? labels.less : labels.all;
    cards('history', expanded ? history : history.slice(0, 4));
  }

  document.querySelector('form').addEventListener('submit', event => {
    event.preventDefault();
    if (input.value.trim()) act('search', input.value.trim());
  });
  document.addEventListener('click', event => {
    const button = event.target.closest('button[data-action]');
    if (button) act(button.dataset.action, button.dataset.url || '');
  });
  more.addEventListener('click', () => { expanded = !expanded; renderHistory(); });

  function remote(key) {
    const current = document.activeElement;
    const controls = Array.from(document.querySelectorAll('button,input'))
      .filter(node => !node.disabled && node.getClientRects().length);
    if (!controls.includes(current)) {
      if (key === 'up' && window.scrollY === 0) return false;
      input.focus();
      return true;
    }
    if (key === 'ok') {
      if (current === input) act('keyboard', input.value);
      else current.click();
      return true;
    }
    const origin = current.getBoundingClientRect();
    const horizontal = key === 'left' || key === 'right';
    const centerX = r => (r.left + r.right) / 2;
    const centerY = r => (r.top + r.bottom) / 2;
    let nearest = null;
    let best = Infinity;
    for (const node of controls) {
      if (node === current) continue;
      const box = node.getBoundingClientRect();
      const dx = centerX(box) - centerX(origin);
      const dy = centerY(box) - centerY(origin);
      if (horizontal && (box.bottom <= origin.top || box.top >= origin.bottom)) continue;
      if (!horizontal && box.top < origin.bottom && box.bottom > origin.top) continue;
      const forward = {left: -dx, right: dx, up: -dy, down: dy}[key];
      if (!(forward > 1)) continue;
      const side = horizontal ? Math.abs(dy) : Math.max(0, box.left - centerX(origin), centerX(origin) - box.right);
      const score = forward + side * 2;
      if (score < best) { nearest = node; best = score; }
    }
    if (nearest) nearest.focus();
    else if (key === 'up') return false;
    return true;
  }

  window.RahaHomePage = {
    remote,
    render(data) {
      document.documentElement.dir = data.dir;
      document.documentElement.lang = data.lang;
      document.body.classList.toggle('light', data.theme === 'light');
      labels = data.lang === 'fa' ? {
        title:'جستجوگر تلویزیونی رها', ph:'جست‌وجو یا وارد کردن نشانی', search:'جست‌وجو',
        quick:'میان‌برها', fav:'علاقه‌مندی‌ها', recent:'بازدیدهای اخیر', empty:'با دکمهٔ ستاره سایت‌ها را اضافه کنید.',
        iptv:'تلویزیون اینترنتی', files:'رسانه‌های محلی', settings:'تنظیمات', voice:'جست‌وجوی صوتی',
        newTab:'تب جدید', all:'همه', less:'کمتر'
      } : {
        title:'Raha TVBROWSER', ph:'Search or enter an address', search:'Search',
        quick:'Shortcuts', fav:'Favorites', recent:'Recent visits', empty:'Use the star button to add sites.',
        iptv:'IPTV', files:'Local media', settings:'Settings', voice:'Voice search',
        newTab:'New tab', all:'View all', less:'Show less'
      };
      document.body.classList.toggle('private', !!data.private);
      if (data.private) labels.title += data.lang === 'fa' ? ' · خصوصی' : ' · Private';
      byId('quickSection').hidden = data.shortcuts === false;
      byId('favSection').hidden = data.pins === false;
      document.title = labels.title;
      const text = {title:'title', searchButton:'search', quickTitle:'quick', favTitle:'fav', recentTitle:'recent', newTab:'newTab'};
      for (const id in text) byId(id).textContent = labels[text[id]];
      for (const id of ['iptv', 'files', 'settings', 'voice']) byId(id).setAttribute('aria-label', labels[id]);
      input.placeholder = labels.ph;
      input.setAttribute('aria-label', labels.ph);
      const focused = document.activeElement;
      const actionUrl = focused && focused.dataset.url;
      const activeList = actionUrl && focused.parentElement.id;
      cards('favorites', data.favorites || [], labels.empty);
      const watch = data.private ? [] : data.watch || [];
      byId('watchSection').hidden = !watch.length;
      byId('watchTitle').textContent = data.lang === 'fa' ? 'ادامهٔ تماشا' : 'Continue watching';
      cards('watch', watch);
      history = data.private || data.recent === false ? [] : (data.history || []).slice(0, 10);
      renderHistory();
      if (activeList && !focused.isConnected) {
        const replacement = Array.from(byId(activeList).children).find(node => node.dataset.url === actionUrl);
        (replacement || input).focus();
      }
    }
  };
})();
