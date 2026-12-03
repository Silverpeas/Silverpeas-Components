/*
 * Copyright (C) 2000 - 2026 Silverpeas
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * As a special exception to the terms and conditions of version 3.0 of
 * the GPL, you may redistribute this Program in connection with Free/Libre
 * Open Source Software ("FLOSS") applications as described in Silverpeas's
 * FLOSS exception. You should have received a copy of the text describing
 * the FLOSS exception, and it is also available here:
 * "http://www.silverpeas.org/docs/core/legal/floss_exception.html"
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
/* Discussion history uses the platform AJAX helper so security tokens are preserved. */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// Run the actual channel and history scripts with a controlled animation-frame clock.
function open(saved, messageId = '') {
  const frames = [];
  const writes = [];
  let scrollTop = 0;
  let contentShift = 0;
  let resize;
  let observing = false;
  class Element extends EventTarget {
    dataset = {};
    classList = {toggle() {}, add() {}, remove() {}};
    querySelector() { return null; }
    querySelectorAll() { return []; }
    getAttribute() { return 'Channels'; }
    setAttribute() {}
    getBoundingClientRect() { return {top: 400 + contentShift - scrollTop, bottom: 60}; }
  }
  const ids = new Map(['discussion', 'discussion-channels', 'discussion-channels-toggle',
    'discussion-channel-list', 'discussion-channels-error', 'discussion-channels-close',
    'discussion-channels-unread', 'discussion-history', 'discussion-older', 'discussion-error',
    'message-saved', 'message-target', 'discussion-body'].map(id => [id, new Element()]));
  const discussion = ids.get('discussion');
  discussion.dataset = {userId: '2', instanceId: 'discussion1', channelScope: 'main', channels: '/silverpeas/discussion1/channels', messageId};
  const header = new Element();
  header.getBoundingClientRect = () => ({bottom: Math.max(60, 160 - scrollTop)});
  discussion.querySelector = () => header;
  const page = new Element();
  page.dataset.more = 'false';
  const history = ids.get('discussion-history');
  history.querySelector = selector => selector === '.discussion-page:first-child' ? page : null;
  history.contains = () => true;
  const textarea = ids.get('discussion-body');
  textarea.form = new Element();
  textarea.form.elements = {};
  let restoredBody;
  textarea.addEventListener('input', () => { restoredBody = textarea.value; });
  const document = new EventTarget();
  document.documentElement = new Element();
  const classes = new Set(['discussion-initializing']);
  document.documentElement.classList = {remove: value => classes.delete(value)};
  document.getElementById = id => ids.get(id) || null;
  document.querySelector = () => null;
  const window = new EventTarget();
  window.top = window;
  window.history = {scrollRestoration: 'auto'};
  window.clearTimeout = () => {};
  window.location = {hash: '', href: 'http://localhost/silverpeas/discussion1/channels'};
  window.matchMedia = () => Object.assign(new EventTarget(), {matches: false});
  window.requestAnimationFrame = callback => frames.push(callback);
  window.DiscussionChannelDrafts = new Map(saved ? [['2:discussion1:main', saved]] : []);
  window.DiscussionScroll = {
    get scrollTop() { return scrollTop; },
    set scrollTop(value) { writes.push(value); scrollTop = value; },
    scrollHeight: 1000,
    getBoundingClientRect: () => ({top: 60}),
    addEventListener() {}
  };
  const observed = [];
  const context = vm.createContext({document, window, Event, URL,
    ResizeObserver: class {
      constructor(callback) { resize = callback; }
      observe() { observing = true; }
      disconnect() { observing = false; }
    },
    IntersectionObserver: class {
      observe(node) { observed.push(node); }
      disconnect() {}
    }
  });
  for (const script of ['discussion-channels.js', 'discussion.js']) {
    vm.runInContext(fs.readFileSync(path.join(__dirname,
      '../../main/webapp/discussion/jsp/javaScript', script), 'utf8'), context);
  }
  document.dispatchEvent(new Event('DOMContentLoaded'));
  const tick = () => frames.splice(0).forEach(callback => callback());
  const navigate = () => {
    const link = {closest: () => ({dataset: {channelScope: 'other'}})};
    const event = new Event('click');
    Object.defineProperties(event, {
      target: {value: {closest: () => link}}, button: {value: 0}
    });
    window.DiscussionChannelDrafts.set('2:discussion1:other', {anchorId: 'message-saved'});
    document.dispatchEvent(event);
    return new URL(link.href);
  };
  return {visible: () => !classes.has('discussion-initializing'), writes, observed, tick, navigate, window, textarea, shift: value => { contentShift = value; if (observing) { resize(); } },
    interact: () => document.dispatchEvent(new Event('wheel')), restoredBody: () => restoredBody};
}

test('returning to a channel restores its draft before a single scroll to the saved anchor', () => {
  const app = open({body: 'Draft', uploads: [], anchorId: 'message-saved', anchorTop: 30, scroll: 200});
  app.tick();
  assert.equal(app.restoredBody(), 'Draft');
  assert.deepEqual(app.writes, []);
  app.tick();
  assert.deepEqual(app.writes, [200, 310]);
  assert.equal(app.observed.length, 1);
  app.tick();
  assert.deepEqual(app.writes, [200, 310]);
});

test('a removed saved anchor falls back to the saved offset without an intermediate scroll', () => {
  const app = open({body: '', uploads: [], anchorId: 'message-removed', scroll: 200});
  app.tick();
  app.tick();
  assert.deepEqual(app.writes, [200]);
});

test('a notification targeting another message overrides the saved reading position', () => {
  const app = open({body: '', uploads: [], anchorId: 'message-saved', scroll: 200}, 'target');
  app.tick();
  app.tick();
  assert.deepEqual(app.writes, [332]);
});

test('a new channel still opens at its latest messages', () => {
  const app = open();
  app.tick();
  app.tick();
  assert.deepEqual(app.writes, [1000]);
});

// The header initially includes the breadcrumb, then sticks after scrolling.
test('restoring an anchor accounts for the collapsed sticky header in the same frame', () => {
  const app = open({body: '', uploads: [], anchorId: 'message-saved', anchorTop: 140, scroll: 200});
  app.tick();
  app.tick();
  assert.deepEqual(app.writes, [200]);
});

test('channel navigation loads the saved message without a fragment or target marker', () => {
  const url = open().navigate();
  assert.equal(url.pathname, '/silverpeas/discussion1/messages/saved');
  assert.equal(url.hash, '');
});


test('native scroll restoration cannot override the channel position', () => {
  assert.equal(open().window.history.scrollRestoration, 'manual');
});

test('leaving without clicking a channel saves the latest scroll position', () => {
  const app = open();
  app.tick();
  app.tick();
  app.window.DiscussionScroll.scrollTop = 275;
  app.window.dispatchEvent(new Event('pagehide'));
  assert.equal(app.window.DiscussionChannelDrafts.get('2:discussion1:main').scroll, 275);
});

test('leaving before initial positioning cannot overwrite the saved position', () => {
  const app = open({scroll: 275, body: '', uploads: []});
  app.window.dispatchEvent(new Event('pagehide'));
  assert.equal(app.window.DiscussionChannelDrafts.get('2:discussion1:main').scroll, 275);
});

test('submitting a message does not restore the previous reading position', () => {
  const app = open({scroll: 275, body: '', uploads: []});
  app.tick();
  app.tick();
  app.textarea.form.dispatchEvent(new Event('submit'));
  app.window.dispatchEvent(new Event('pagehide'));
  assert.equal(app.window.DiscussionChannelDrafts.has('2:discussion1:main'), false);
});


test('late content layout keeps the saved message at the same reading offset', () => {
  const app = open({body: '', uploads: [], anchorId: 'message-saved', anchorTop: 30, scroll: 200});
  app.tick();
  app.tick();
  app.shift(180);
  assert.deepEqual(app.writes, [200, 310, 490]);
  app.shift(180);
  assert.deepEqual(app.writes, [200, 310, 490]);
});

test('layout restoration stops as soon as the user resumes scrolling', () => {
  const app = open({body: '', uploads: [], anchorId: 'message-saved', anchorTop: 30, scroll: 200});
  app.tick();
  app.tick();
  app.interact();
  app.shift(180);
  assert.deepEqual(app.writes, [200, 310]);
});


test('successive visits without user scrolling never accumulate restoration drift', () => {
  let saved = {body: '', uploads: [], anchorId: 'message-saved', anchorTop: 140, scroll: 200};
  for (let visit = 0; visit < 5; visit++) {
    const app = open(saved, 'saved');
    app.tick();
    app.tick();
    // Simulate a small browser/layout discrepancy just before leaving the channel.
    app.window.DiscussionScroll.scrollTop = 194;
    app.window.dispatchEvent(new Event('pagehide'));
    saved = app.window.DiscussionChannelDrafts.get('2:discussion1:main');
    assert.equal(saved.scroll, 200);
    assert.equal(saved.anchorId, 'message-saved');
    assert.equal(saved.anchorTop, 140);
  }
});

test('deliberate scrolling replaces the previous saved position', () => {
  const app = open({body: '', uploads: [], anchorId: 'message-saved', anchorTop: 140, scroll: 200});
  app.tick();
  app.tick();
  app.interact();
  app.window.DiscussionScroll.scrollTop = 275;
  app.window.dispatchEvent(new Event('pagehide'));
  assert.equal(app.window.DiscussionChannelDrafts.get('2:discussion1:main').scroll, 275);
});

for (const saved of [undefined, {body: '', uploads: [], anchorId: 'message-saved', anchorTop: 140, scroll: 200}]) {
  test('reveal the layout only after restoring accordions, drafts and initial scroll: ' + Boolean(saved), () => {
    const app = open(saved);
    assert.equal(app.visible(), false);
    app.tick();
    assert.equal(app.visible(), false);
    app.tick();
    assert.equal(app.visible(), true);
    assert.ok(app.writes.length > 0);
  });
}
