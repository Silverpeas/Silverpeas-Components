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
/* The channel selection is part of each URL, never shared session state. */
(() => {
  'use strict';
  document.addEventListener('DOMContentLoaded', () => {
    const discussion = document.getElementById('discussion');
    const nav = document.getElementById('discussion-channels');
    const toggle = document.getElementById('discussion-channels-toggle');
    if (!discussion || !nav || !toggle || window.DiscussionContext?.embedded) { return; }
    const scope = discussion.dataset.channelScope || 'main';
    const list = document.getElementById('discussion-channel-list');
    const error = document.getElementById('discussion-channels-error');
    const media = window.matchMedia('(max-width: 760px)');
    const close = document.getElementById('discussion-channels-close');
    const setOpen = (open, remember = false) => {
      nav.hidden = !open;
      discussion.classList.toggle('discussion-channels-open', open);
      toggle.setAttribute('aria-expanded', String(open));
      close.setAttribute('aria-expanded', String(open));
      discussion.querySelector('.discussion-workspace').inert = open && media.matches;
      if (remember) { window.DiscussionViewState?.rememberChannels(open); }
      window.dispatchEvent(new Event('resize'));
    };
    toggle.addEventListener('click', () => { setOpen(true, true); close.focus(); });
    close.addEventListener('click', () => { setOpen(false, true); toggle.focus(); });
    const actions = document.getElementById('discussion-channel-actions');
    const copyForm = document.getElementById('discussion-copy-channel-link');
    let copying = false;
    let submittingCopy = false;
    copyForm?.addEventListener('submit', async event => {
      if (submittingCopy) { return; }
      event.preventDefault();
      if (copying) { return; }
      copying = true;
      const link = new URL('Main', copyForm.action).href;
      try {
        await navigator.clipboard.writeText(link);
      } catch {
        // Silverpeas also runs in contexts without the asynchronous clipboard API.
        const input = document.createElement('textarea');
        input.value = link;
        document.body.append(input);
        input.select();
        try {
          if (!document.execCommand('copy')) {
            window.prompt(copyForm.querySelector('button').textContent.trim(), link);
          }
        } finally {
          input.remove();
        }
      } finally {
        // A form cannot submit again while its initial submit event is dispatching.
        setTimeout(() => {
          copying = false;
          submittingCopy = true;
          try {
            copyForm.requestSubmit();
          } finally {
            submittingCopy = false;
          }
        }, 0);
      }
    });
    const deleteButton = document.getElementById('discussion-delete-channel');
    deleteButton?.addEventListener('click', () => {
      actions.open = false;
      const dialog = document.getElementById('discussion-delete-confirmation');
      const checkbox = dialog.querySelector('input');
      const progress = dialog.querySelector('[role=status]');
      const error = dialog.querySelector('[role=alert]');
      const controller = new AbortController();
      let busy = false;
      checkbox.checked = true;
      checkbox.disabled = false;
      progress.hidden = true;
      error.hidden = true;
      window.jQuery(dialog).popup('confirmation', {
        title: deleteButton.textContent.trim(),
        buttonTextYes: dialog.dataset.delete,
        buttonTextNo: dialog.dataset.cancel,
        callbackOnClose: () => controller.abort(),
        callback: () => {
          submitDeletion();
          return false;
        }
      });
      async function submitDeletion() {
        if (busy) { return; }
        busy = true;
        checkbox.disabled = true;
        error.hidden = true;
        try {
          if (checkbox.checked) {
            progress.hidden = false;
            const response = await fetch(document.getElementById('discussion-export-channel').action,
                {signal: controller.signal, cache: 'no-store'});
            if (!response.ok || response.headers.get('Content-Type')?.split(';')[0] !== 'application/zip') {
              throw new Error('Channel export failed');
            }
            const blob = await response.blob();
            controller.signal.throwIfAborted();
            const link = document.createElement('a');
            link.href = URL.createObjectURL(blob);
            link.download = 'canal-' + scope + '.zip';
            document.body.append(link);
            link.click();
            link.remove();
            setTimeout(() => URL.revokeObjectURL(link.href), 60000);
          }
          deleteButton.form.elements.confirmed.value = 'true';
          deleteButton.form.requestSubmit();
        } catch (failure) {
          if (!controller.signal.aborted) {
            error.hidden = false;
            progress.hidden = true;
            checkbox.disabled = false;
            busy = false;
          }
        }
      }
    });
    document.addEventListener('click', event => {
      if (actions?.open && !actions.contains(event.target)) { actions.open = false; }
    });
    document.addEventListener('keydown', event => {
      if (event.key === 'Escape' && actions?.open) {
        actions.open = false;
        actions.querySelector('summary').focus();
        return;
      }
      if (event.key === 'Escape' && !nav.hidden && !document.querySelector('dialog[open]')) {
        setOpen(false, true); toggle.focus();
      }
    });
    media.addEventListener('change', () => setOpen(!nav.hidden));
    setOpen(window.DiscussionViewState?.channelsOpen(true) ?? true);
    if (media.matches && !nav.hidden) { close.focus(); }
    const grip = '.discussion-channel-grip';
    const orderKey = 'discussion.channelOrder:' + JSON.stringify([
      discussion.dataset.userId, discussion.dataset.instanceId
    ]);
    const movableRows = () => Array.from(list.querySelectorAll(grip), button => button.parentElement);
    const saveOrder = () => {
      try {
        localStorage.setItem(orderKey, JSON.stringify(movableRows().map(row => row.dataset.channelScope)));
      } catch { /* Storage can be disabled. */ }
    };
    const restoreOrder = () => {
      let saved;
      try { saved = JSON.parse(localStorage.getItem(orderKey)); } catch { return; }
      if (!Array.isArray(saved)) { return; }
      const rows = movableRows();
      const rank = new Map(saved.map((id, index) => [id, index]));
      const position = row => rank.get(row.dataset.channelScope) ?? Infinity;
      rows.sort((a, b) => position(a) - position(b));
      rows.forEach(row => row.parentElement.append(row));
      if (rows.some(row => !rank.has(row.dataset.channelScope))) { saveOrder(); }
    };
    list.addEventListener('keydown', event => {
      if (!event.target.matches(grip) || !['ArrowUp', 'ArrowDown'].includes(event.key)) { return; }
      event.preventDefault();
      const row = event.target.parentElement;
      const up = event.key === 'ArrowUp';
      const target = up ? row.previousElementSibling : row.nextElementSibling;
      if (!target?.querySelector(grip)) { return; }
      if (up) { target.before(row); } else { target.after(row); }
      event.target.focus();
      saveOrder();
    });
    let drag;
    const clearDrag = () => {
      drag?.target?.classList.remove('drop-above', 'drop-below');
      drag = null;
    };
    list.addEventListener('pointerdown', event => {
      if (!event.target.matches(grip) || event.button !== 0 || !event.isPrimary) { return; }
      event.preventDefault();
      drag = {scope: event.target.parentElement.dataset.channelScope, id: event.pointerId};
      list.setPointerCapture(event.pointerId);
    });
    const locateDrop = event => {
      drag.target?.classList.remove('drop-above', 'drop-below');
      const target = document.elementFromPoint(event.clientX, event.clientY)?.closest('[data-channel-scope]');
      drag.target = null;
      const rows = movableRows();
      const from = rows.findIndex(row => row.dataset.channelScope === drag.scope);
      const to = rows.indexOf(target);
      if (from < 0 || to < 0 || from === to) { return; }
      drag.row = rows[from];
      drag.above = to < from;
      drag.target = target;
      target.classList.add(drag.above ? 'drop-above' : 'drop-below');
    };
    list.addEventListener('pointermove', event => {
      if (drag?.id === event.pointerId) { locateDrop(event); }
    });
    list.addEventListener('pointerup', event => {
      if (drag?.id !== event.pointerId) { return; }
      locateDrop(event);
      if (drag.target) {
        if (drag.above) { drag.target.before(drag.row); } else { drag.target.after(drag.row); }
        saveOrder();
      }
      clearDrag();
    });
    list.addEventListener('lostpointercapture', clearDrag);
    const markCurrent = () => {
      restoreOrder();
      let unread = 0;
      list.querySelectorAll('[data-channel-scope]').forEach(row => {
        const current = row.dataset.channelScope === scope;
        const link = row.querySelector('a');
        if (current) {
          link.setAttribute('aria-current', 'page');
          if (actions) { row.append(actions); }
        }
        row.classList.toggle('discussion-channel-unread', Number(row.dataset.unread) > 0);
        if (!current && row.dataset.archived !== 'true') { unread += Number(row.dataset.unread) || 0; }
      });
      const count = document.getElementById('discussion-channels-unread');
      count.hidden = unread === 0;
      count.textContent = unread > 99 ? '99+' : String(unread);
    };
    markCurrent();
    const selectedArchives = actions?.closest('#discussion-channel-archives');
    if (selectedArchives) { selectedArchives.open = true; }
    let refreshTimer;
    let source;
    let alive = true;
    const refresh = async () => {
      try {
        const response = await sp.ajaxRequest(discussion.dataset.channels).send();
        if (!alive) { return; }
        const page = new DOMParser().parseFromString(response.responseText, 'text/html');
        const updated = page.querySelector('.discussion-channel-groups');
        if (!updated) { throw new Error('Invalid channel response'); }
        const general = updated.querySelector('[data-channel-scope="main"] a');
        if (scope !== 'main' && general
            && ![...updated.querySelectorAll('[data-channel-scope]')]
                .some(row => row.dataset.channelScope === scope)) {
          window.location.replace(general.getAttribute('href'));
          return;
        }
        const focusedAction = actions?.contains(document.activeElement) ? document.activeElement : null;
        const focusedScope = list.contains(document.activeElement)
            ? document.activeElement.closest('[data-channel-scope]')?.dataset.channelScope : null;
        const archivesOpen = list.querySelector('#discussion-channel-archives')?.open === true;
        list.replaceChildren(document.importNode(updated, true));
        const archives = list.querySelector('#discussion-channel-archives');
        if (archives) { archives.open = archivesOpen; }
        error.hidden = true;
        markCurrent();
        if (focusedAction) {
          focusedAction.focus();
        } else if (focusedScope) {
          [...list.querySelectorAll('[data-channel-scope]')]
              .find(row => row.dataset.channelScope === focusedScope)?.querySelector('a').focus();
        }
      } catch (failure) { if (alive) { error.hidden = false; } }
    };
    const changed = event => {
      try {
        if (event && JSON.parse(event.data).instanceId !== discussion.dataset.instanceId) { return; }
      } catch (failure) { return; }
      window.clearTimeout(refreshTimer);
      refreshTimer = window.setTimeout(refresh, 150);
    };
    const connect = () => {
      source = window.top.spServerEventSource || window.spServerEventSource;
      if (source?.isEnabled()) {
        source.addEventListener('DISCUSSION_CHANGED', changed, window.DiscussionContext.eventId('discussionChannels'));
        source.addEventListener('OPEN_EVENT_SOURCE', refresh, window.DiscussionContext.eventId('discussionChannelsOpen'));
      }
    };
    if (typeof whenSilverpeasReady === 'function') { whenSilverpeasReady(connect); } else { connect(); }
    const dialog = document.getElementById('discussion-channel-dialog');
    if (dialog) {
      const form = dialog.querySelector('form');
      const accessMode = form.elements.channelAccess;
      const grants = form.querySelector('#discussion-channel-grants');
      let picker;
      let pickerReady = false;
      let creating = false;
      const updateGrantSelect = () => {
        grants.hidden = accessMode.value !== 'restricted';
        if (!grants.hidden && !picker) {
          picker = new UserGroupSelect({
            rootContainerId: 'discussion-channel-picker',
            componentIdFilter: discussion.dataset.instanceId,
            currentUserId: discussion.dataset.userId,
            roleFilter: ['writer'],
            multiple: true,
            selectionType: 'USER_GROUP',
            userInputName: 'channelWriterUsers',
            groupInputName: 'channelWriterGroups'
          });
          picker.ready(() => { pickerReady = true; resetPicker(); });
        }
      };
      const resetPicker = () => {
        if (pickerReady) {
          const saved = creating ? [] : Array.from(grants.querySelector('template').content.children,
              entry => entry.dataset.grant);
          const ids = prefix => saved.filter(id => id.startsWith(prefix)).map(id => id.slice(2));
          form.elements.channelWriterUsers.value = ids('u:').join(',');
          form.elements.channelWriterGroups.value = ids('g:').join(',');
          jQuery(form.elements.channelWriterUsers).trigger('change');
        }
      };
      grants?.closest('fieldset').addEventListener('change', event => {
        if (event.target.name === 'channelAccess') { updateGrantSelect(); }
      });
      form.addEventListener('formdata', event => {
        if (pickerReady && accessMode.value === 'restricted') {
          picker.getSelectedUserIds().forEach(id => event.formData.append('writerGrants', 'u:' + id));
          picker.getSelectedGroupIds().forEach(id => event.formData.append('writerGrants', 'g:' + id));
        }
      });
      const awaitingPicker = () => accessMode?.value === 'restricted' && !pickerReady;
      form.addEventListener('submit', event => {
        if (awaitingPicker()) { event.preventDefault(); }
      });
      const openDialog = create => {
        form.action = create ? form.dataset.create : form.dataset.update;
        form.elements.name.value = create ? '' : form.elements.name.dataset.current || document.getElementById('discussion-channel-title').textContent;
        form.elements.description.value = create ? '' : form.elements.description.dataset.current;
        if (accessMode) {
          creating = create;
          const rights = grants.closest('fieldset');
          rights.hidden = rights.disabled = !create && rights.dataset.main === 'true';
          accessMode.value = !create && grants.dataset.restricted === 'true' ? 'restricted' : 'inherited';
          resetPicker();
          updateGrantSelect();
        }
        window.jQuery(dialog).popup('validation', {
          title: create ? dialog.dataset.createTitle : dialog.dataset.manageTitle,
          width: 'auto',
          callback: () => {
            if (awaitingPicker() || !form.reportValidity()) { return false; }
            form.requestSubmit();
            return true;
          }
        });
      };
      const importDialog = document.getElementById('discussion-import-dialog');
      document.addEventListener('click', event => {
        const link = event.target.closest('a[href="#discussion-channel-create"], a[href="#discussion-channel-import"]');
        if (!link) { return; }
        event.preventDefault();
        if (link.hash === '#discussion-channel-create') {
          openDialog(true);
        } else {
          const importForm = importDialog.querySelector('form');
          importForm.reset();
          window.jQuery(importDialog).popup('validation', {
            title: importDialog.dataset.title,
            buttonTextYes: importDialog.dataset.title,
            callback: () => {
              if (!importForm.reportValidity()) { return false; }
              importForm.requestSubmit();
              return true;
            }
          });
        }
      });
      document.getElementById('discussion-manage-channel')?.addEventListener('click', () => {
        actions.open = false;
        actions.querySelector('summary').focus();
        openDialog(false);
      });
    }
    const preference = document.getElementById('discussion-channel-notification-mode');
    if (preference) { preference.value = preference.dataset.current || 'ALL'; }
    // Retain File objects in the shell, together with text and reading position, per user/channel.
    // The native navigation reloads this iframe while the shell and its map remain alive.
    const shell = window.top;
    shell.DiscussionChannelDrafts ||= new Map();
    const drafts = shell.DiscussionChannelDrafts;
    // The browser must not overwrite our per-channel position after navigation.
    if (window.history) { window.history.scrollRestoration = 'manual'; }
    let positionReady = false;
    let submitted = false;
    let readingPositionChanged = false;
    const readingMoved = () => { readingPositionChanged = true; };
    document.addEventListener('wheel', readingMoved, {passive: true});
    document.addEventListener('touchmove', readingMoved, {passive: true});
    document.addEventListener('keydown', event => {
      if (['ArrowUp', 'ArrowDown', 'PageUp', 'PageDown', 'Home', 'End', ' '].includes(event.key) &&
          !event.target.closest('input, textarea, select, [contenteditable="true"]')) {
        readingMoved();
      }
    });
    document.addEventListener('pointerdown', event => {
      // A native scrollbar drag targets the document, rather than a message or channel link.
      if (event.target === document.documentElement || event.target === document.body) { readingMoved(); }
    });
    const key = discussion.dataset.userId + ':' + discussion.dataset.instanceId + ':' + scope;
    const textarea = document.getElementById('discussion-body');
    const composer = textarea?.form;
    const save = () => {
      const headerBottom = discussion.querySelector('.discussion-header').getBoundingClientRect().bottom;
      const anchor = [...discussion.querySelectorAll('#discussion-history .discussion-message')]
          .find(row => !row.hidden && row.getBoundingClientRect().bottom > headerBottom);
      const uploads = ['images', 'files'].map(name => ({name, files:[...(composer?.elements[name]?.files || [])]}));
      // Never turn a restoration discrepancy (rounding, clamping or late layout) into
      // the next reference. Repeated visits without scrolling must keep the original anchor.
      const previous = drafts.get(key);
      const keepPosition = previous && !readingPositionChanged &&
          (!discussion.dataset.messageId || previous.anchorId === 'message-' + discussion.dataset.messageId);
      const position = keepPosition ? previous : {
        anchorId: anchor?.id,
        anchorTop: anchor?.getBoundingClientRect().top - headerBottom,
        scroll: window.DiscussionScroll?.scrollTop || 0
      };
      drafts.delete(key);
      drafts.set(key, {body: textarea?.value || '', uploads,
        anchorId: position.anchorId, anchorTop: position.anchorTop, scroll: position.scroll});
      if (drafts.size > 30) { drafts.delete(drafts.keys().next().value); }
    };
    const saved = drafts.get(key);
    if (saved && textarea) {
      textarea.value = saved.body;
      window.requestAnimationFrame(() => {
        textarea.dispatchEvent(new Event('input', {bubbles:true}));
        saved.uploads.forEach(upload => {
          const input = composer.elements[upload.name];
          if (input && upload.files.length) {
            const transfer = new DataTransfer();
            upload.files.forEach(file => transfer.items.add(file));
            input.files = transfer.files;
            input.dispatchEvent(new Event('change', {bubbles:true}));
          }
        });
      });
    }
    // Restore the saved position instead of first scrolling to unread/latest messages.
    document.addEventListener('discussion:initial-position', event => {
      positionReady = true;
      if (!saved || !window.DiscussionScroll) { return; }
      const restoringAnchor = !discussion.dataset.messageId || saved.anchorId === 'message-' + discussion.dataset.messageId;
      const anchor = restoringAnchor && saved.anchorId && document.getElementById(saved.anchorId);
      if (anchor) {
        // Restore the document offset first so the sticky header has its saved geometry.
        window.DiscussionScroll.scrollTop = saved.scroll;
        const header = discussion.querySelector('.discussion-header');
        const history = document.getElementById('discussion-history');
        const align = () => {
          const current = document.getElementById(saved.anchorId);
          if (current && !current.hidden) {
            const delta = current.getBoundingClientRect().top - header.getBoundingClientRect().bottom - saved.anchorTop;
            if (Math.abs(delta) > 1) { window.DiscussionScroll.scrollTop += delta; }
          }
        };
        align();
        // Rich content, images and the sticky header can settle after the initial frames.
        // Keep the reading anchor until the user deliberately takes over scrolling.
        const observer = new ResizeObserver(align);
        observer.observe(history);
        observer.observe(header);
        const stop = () => {
          observer.disconnect();
          ['wheel', 'touchstart', 'pointerdown', 'keydown'].forEach(type =>
            document.removeEventListener(type, stop, true));
        };
        ['wheel', 'touchstart', 'pointerdown', 'keydown'].forEach(type =>
          document.addEventListener(type, stop, {capture: true, passive: true}));
        window.addEventListener('pagehide', stop, {once: true});
        event.preventDefault();
      } else if (!discussion.dataset.messageId) {
        window.DiscussionScroll.scrollTop = saved.scroll;
        event.preventDefault();
      }
    }, {once: true});
    // Native navigation may follow a successful POST with a fresh page.
    composer?.addEventListener('submit', () => {
      submitted = true;
      drafts.delete(key);
    });
    document.addEventListener('click', event => {
      const link = event.target.closest('.discussion-channel-link');
      if (link && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey && event.button === 0) {
        save();
        const targetScope = link.closest('[data-channel-scope]').dataset.channelScope;
        const targetDraft = drafts.get(discussion.dataset.userId + ':' + discussion.dataset.instanceId + ':' + targetScope);
        if (targetDraft?.anchorId?.startsWith('message-')) {
          const base = new URL(discussion.dataset.channels, window.location.href);
          base.pathname = base.pathname.replace(/\/channels$/, '/messages/' + targetDraft.anchorId.slice(8));
          // Loading the anchor's page must not trigger native fragment scrolling or :target.
          base.hash = '';
          link.href = base.href;
        }
        if (media.matches) { setOpen(false); }
      }
    });
    window.addEventListener('pagehide', () => {
      if (positionReady && !submitted) { save(); }
      alive = false;
      window.clearTimeout(refreshTimer);
      source?.removeEventListener('DISCUSSION_CHANGED', changed);
      source?.removeEventListener('OPEN_EVENT_SOURCE', refresh);
    });
    window.addEventListener('pageshow', event => { if (event.persisted) { alive = true; connect(); refresh(); } });
  });
})();
