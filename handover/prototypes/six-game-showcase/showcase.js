(function () {
  'use strict';

  var state = {
    manifest: null,
    gameId: null,
    stageId: null,
    locale: 'en',
    theme: 'dark',
    compare: 'side'
  };

  var els = {
    body: document.body,
    gameRail: document.getElementById('game-rail'),
    stagePills: document.getElementById('stage-pills'),
    stageCounter: document.getElementById('stage-counter'),
    bannerCover: document.getElementById('game-banner-cover'),
    bannerTitle: document.getElementById('game-banner-title'),
    bannerDesc: document.getElementById('game-banner-desc'),
    bannerPills: document.getElementById('game-banner-pills'),
    beforeBadge: document.getElementById('before-badge'),
    beforeFrame: document.getElementById('before-frame'),
    beforeCaption: document.getElementById('before-caption'),
    afterBadge: document.getElementById('after-badge'),
    afterFrame: document.getElementById('after-frame'),
    afterCaption: document.getElementById('after-caption'),
    noteIdentity: document.getElementById('note-identity'),
    notePrivacy: document.getElementById('note-privacy'),
    noteVerification: document.getElementById('note-verification')
  };

  function clearNode(node) {
    while (node.firstChild) {
      node.removeChild(node.firstChild);
    }
  }

  function resolveVariant(variants, locale, theme) {
    if (!variants) {
      return null;
    }
    var exactKey = locale + '-' + theme;
    if (variants[exactKey]) {
      return { src: variants[exactKey], note: null, exact: true };
    }
    var altTheme = theme === 'dark' ? 'light' : 'dark';
    var sameLocaleKey = locale + '-' + altTheme;
    if (variants[sameLocaleKey]) {
      return {
        src: variants[sameLocaleKey],
        note: 'Historical capture available in ' + locale.toUpperCase() + ' · ' + altTheme,
        exact: false
      };
    }
    var altLocale = locale === 'en' ? 'ar' : 'en';
    var sameThemeKey = altLocale + '-' + theme;
    if (variants[sameThemeKey]) {
      return {
        src: variants[sameThemeKey],
        note: 'Historical capture available in ' + altLocale.toUpperCase() + ' · ' + theme,
        exact: false
      };
    }
    var keys = Object.keys(variants);
    if (keys.length > 0) {
      return {
        src: variants[keys[0]],
        note: 'Historical capture (' + keys[0] + ')',
        exact: false
      };
    }
    return null;
  }

  function renderFrame(container, badgeEl, captionEl, resolved, altText, emptyTitle, emptyBody, defaultBadge) {
    clearNode(container);
    clearNode(captionEl);

    if (!resolved) {
      badgeEl.textContent = defaultBadge;
      var empty = document.createElement('div');
      empty.className = 'sc-empty-state';
      var title = document.createElement('p');
      title.className = 'sc-empty-title';
      title.textContent = emptyTitle;
      var body = document.createElement('p');
      body.className = 'sc-empty-body';
      body.textContent = emptyBody;
      empty.appendChild(title);
      empty.appendChild(body);
      container.appendChild(empty);

      var noteSpan = document.createElement('span');
      noteSpan.textContent = emptyTitle;
      captionEl.appendChild(noteSpan);
      return;
    }

    badgeEl.textContent = resolved.note ? resolved.note : defaultBadge;

    var bezel = document.createElement('div');
    bezel.className = 'sc-device-bezel';
    var img = document.createElement('img');
    img.src = resolved.src;
    img.alt = altText;
    img.loading = 'eager';
    bezel.appendChild(img);
    container.appendChild(bezel);

    var labelSpan = document.createElement('span');
    labelSpan.textContent = altText;
    var codeEl = document.createElement('code');
    codeEl.textContent = resolved.src.replace('./images/', '');
    captionEl.appendChild(labelSpan);
    captionEl.appendChild(codeEl);
  }

  function updateControls() {
    els.body.setAttribute('data-compare', state.compare);

    document.querySelectorAll('[data-set-compare]').forEach(function (btn) {
      btn.setAttribute('aria-pressed', String(btn.getAttribute('data-set-compare') === state.compare));
    });
    document.querySelectorAll('[data-set-locale]').forEach(function (btn) {
      btn.setAttribute('aria-pressed', String(btn.getAttribute('data-set-locale') === state.locale));
    });
    document.querySelectorAll('[data-set-theme]').forEach(function (btn) {
      btn.setAttribute('aria-pressed', String(btn.getAttribute('data-set-theme') === state.theme));
    });
  }

  function syncUrl() {
    try {
      var params = new URLSearchParams();
      if (state.gameId) params.set('game', state.gameId);
      if (state.stageId) params.set('stage', state.stageId);
      params.set('locale', state.locale);
      params.set('theme', state.theme);
      params.set('compare', state.compare);
      window.history.replaceState(null, '', '?' + params.toString());
    } catch (_) {
      // Ignore history errors on file:// origins
    }
  }

  function render() {
    if (!state.manifest) return;
    updateControls();

    var games = state.manifest.games;
    var activeGame = games.find(function (g) { return g.id === state.gameId; }) || games[0];
    state.gameId = activeGame.id;

    var activeStage = activeGame.stages.find(function (s) { return s.id === state.stageId; }) || activeGame.stages[0];
    state.stageId = activeStage.id;

    // Render game tabs
    clearNode(els.gameRail);
    games.forEach(function (game) {
      var btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'sc-game-tab';
      btn.setAttribute('role', 'tab');
      btn.setAttribute('aria-selected', String(game.id === activeGame.id));

      var img = document.createElement('img');
      img.className = 'sc-game-cover';
      img.src = game.cover;
      img.alt = '';
      btn.appendChild(img);

      var meta = document.createElement('span');
      meta.className = 'sc-game-meta';
      var name = document.createElement('span');
      name.className = 'sc-game-name';
      name.textContent = state.locale === 'ar' ? game.titleAr : game.titleEn;
      var tag = document.createElement('span');
      tag.className = 'sc-game-tag';
      tag.textContent = game.accentLabel + ' · ' + game.stages.length + ' stages';
      meta.appendChild(name);
      meta.appendChild(tag);
      btn.appendChild(meta);

      btn.addEventListener('click', function () {
        state.gameId = game.id;
        state.stageId = game.stages[0].id;
        render();
      });

      els.gameRail.appendChild(btn);
    });

    // Render stage pills
    clearNode(els.stagePills);
    var stageIdx = activeGame.stages.indexOf(activeStage) + 1;
    activeGame.stages.forEach(function (stage) {
      var pill = document.createElement('button');
      pill.type = 'button';
      pill.className = 'sc-stage-pill';
      pill.setAttribute('role', 'tab');
      pill.setAttribute('aria-selected', String(stage.id === activeStage.id));
      pill.textContent = state.locale === 'ar' ? stage.labelAr : stage.labelEn;
      pill.addEventListener('click', function () {
        state.stageId = stage.id;
        render();
      });
      els.stagePills.appendChild(pill);
    });
    els.stageCounter.textContent =
      'Stage ' + stageIdx + ' / ' + activeGame.stages.length +
      ' · ' + state.locale.toUpperCase() + ' · ' + state.theme.toUpperCase();

    // Render banner
    els.bannerCover.src = activeGame.cover;
    els.bannerCover.alt = activeGame.titleEn + ' cover artwork';
    els.bannerTitle.textContent =
      state.locale === 'ar'
        ? activeGame.titleAr + ' — ' + activeGame.titleEn
        : activeGame.titleEn + ' · ' + activeGame.titleAr;
    els.bannerDesc.textContent = activeGame.summary;

    clearNode(els.bannerPills);
    [
      { text: activeGame.accentLabel, accent: true },
      { text: activeGame.module, accent: false },
      { text: 'Commit ' + activeGame.commit, accent: false },
      { text: activeGame.testsStatus, accent: false }
    ].forEach(function (item) {
      var span = document.createElement('span');
      span.className = item.accent ? 'sc-meta-pill sc-meta-pill--accent' : 'sc-meta-pill';
      span.textContent = item.text;
      els.bannerPills.appendChild(span);
    });

    // Render Before & After frames
    var beforeResolved = resolveVariant(activeStage.before, state.locale, state.theme);
    var afterResolved = resolveVariant(activeStage.after, state.locale, state.theme);

    var stageName = activeStage.labelEn;
    renderFrame(
      els.beforeFrame,
      els.beforeBadge,
      els.beforeCaption,
      beforeResolved,
      activeGame.titleEn + ' — ' + stageName + ' (Before)',
      'New showcase coverage stage',
      'The pre-redesign PocketTerminal gallery did not capture this specific flow state. Switch to Side-by-Side or After to inspect the rendered Obsidian Amber screen.',
      'PocketTerminal Gallery (Before)'
    );

    renderFrame(
      els.afterFrame,
      els.afterBadge,
      els.afterCaption,
      afterResolved,
      activeGame.titleEn + ' — ' + stageName + ' (After · ' + state.locale.toUpperCase() + ' ' + state.theme + ')',
      'Capture pending',
      'No rendered capture found for this locale/theme combination.',
      'Obsidian Amber · ' + state.locale.toUpperCase() + ' · ' + state.theme
    );

    // Render notes
    els.noteIdentity.textContent = activeStage.identityNote || activeGame.identityNote;
    els.notePrivacy.textContent = activeGame.privacyNote;
    els.noteVerification.textContent = activeGame.verificationNote;

    syncUrl();
  }

  function readQueryParams() {
    try {
      var params = new URLSearchParams(window.location.search);
      var g = params.get('game');
      var s = params.get('stage');
      var l = params.get('locale');
      var t = params.get('theme');
      var c = params.get('compare');
      if (g) state.gameId = g;
      if (s) state.stageId = s;
      if (l === 'en' || l === 'ar') state.locale = l;
      if (t === 'dark' || t === 'light') state.theme = t;
      if (c === 'side' || c === 'before' || c === 'after') state.compare = c;
    } catch (_) {
      // Ignore URL parse errors
    }
  }

  function bindToolbar() {
    document.querySelectorAll('[data-set-compare]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        state.compare = btn.getAttribute('data-set-compare');
        render();
      });
    });
    document.querySelectorAll('[data-set-locale]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        state.locale = btn.getAttribute('data-set-locale');
        render();
      });
    });
    document.querySelectorAll('[data-set-theme]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        state.theme = btn.getAttribute('data-set-theme');
        render();
      });
    });
  }

  readQueryParams();
  bindToolbar();

  fetch('./manifest.json')
    .then(function (res) {
      if (!res.ok) throw new Error('HTTP ' + res.status);
      return res.json();
    })
    .then(function (data) {
      state.manifest = data;
      render();
    })
    .catch(function (err) {
      els.bannerTitle.textContent = 'Failed to load showcase manifest';
      els.bannerDesc.textContent = String(err);
    });
})();
