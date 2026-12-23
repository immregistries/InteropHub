// Change an agenda item's status without reloading the page. Each reply carries
// everything on the page that a status affects. If anything here is missing, the
// form posts normally and the page comes back at the changed item.
(function () {
  var table = document.querySelector('.agenda-main-table');
  if (!table || !window.fetch) {
    return;
  }
  // One change at a time, so an older reply can't overwrite a newer one.
  var queue = Promise.resolve();

  function setBusy(form, busy) {
    form.querySelectorAll('button').forEach(function (button) { button.disabled = busy; });
  }

  function setHtml(el, html) {
    if (el && el.innerHTML !== html) {
      el.innerHTML = html;
    }
  }

  function applyState(data, changedId) {
    var shown = {};
    data.items.forEach(function (item) {
      shown[item.agendaItemId] = true;
      var row = document.getElementById('agenda-item-' + item.agendaItemId);
      if (!row) {
        return;
      }
      // Leave the other rows' controls alone unless their status changed: one may
      // have its menu open, or a change of its own waiting in the queue.
      var cell = row.querySelector('[data-agenda-status]');
      if (String(item.agendaItemId) === changedId || cell.dataset.agendaStatus !== item.status) {
        cell.innerHTML = item.statusHtml;
        cell.dataset.agendaStatus = item.status;
      }
      setHtml(row.querySelector('[data-agenda-time]'), item.timeHtml);
    });
    table.querySelectorAll('tr[data-agenda-item-id]').forEach(function (row) {
      if (!shown[row.dataset.agendaItemId]) {
        row.remove();
      }
    });
    setHtml(document.getElementById('agenda-duration'), data.durationHtml);
    document.getElementById('agenda-progress-text').textContent = data.progressText;
    var progressFinalize = document.getElementById('agenda-progress-finalize');
    if (progressFinalize) {
      progressFinalize.hidden = !data.allAccepted;
    }
    var detailsFinalize = document.getElementById('meeting-status-finalize');
    if (detailsFinalize) {
      detailsFinalize.disabled = data.finalizeBlocked;
      document.getElementById('meeting-status-finalize-help').hidden = !data.finalizeBlocked;
    }
  }

  function send(form, body, itemId) {
    // getAttribute: form.action is the hidden input named "action".
    return fetch(form.getAttribute('action'), {
      method: 'POST',
      headers: { Accept: 'application/json' },
      credentials: 'same-origin',
      body: body
    }).then(function (res) {
      return res.json();
    }).then(function (data) {
      var row = document.getElementById('agenda-item-' + itemId);
      var next = row && (row.nextElementSibling || row.previousElementSibling);
      var hadFocus = document.activeElement === document.body || form.contains(document.activeElement);
      if (data.items) {
        applyState(data, itemId);
      }
      if (!data.ok) {
        window.agendaNotice.error(data.error);
      }
      // The button that was used is gone; keep a keyboard user at the same place.
      var target = hadFocus && (row && row.isConnected ? row : next);
      var more = target && target.querySelector('.agenda-status-more');
      if (more) {
        more.focus({ preventScroll: true });
      }
    }).catch(function () {
      window.agendaNotice.error('Your change may not have been saved. Reload the page and check the item.');
    }).then(function () {
      setBusy(form, false);
    });
  }

  table.addEventListener('submit', function (event) {
    var form = event.target;
    if (!form.matches('.agenda-status-form') || !event.submitter) {
      return;
    }
    event.preventDefault();
    var body = new URLSearchParams(new FormData(form));
    body.set('targetStatus', event.submitter.value);
    var menu = event.submitter.closest('[popover]');
    if (menu) {
      menu.hidePopover();
    }
    setBusy(form, true);
    queue = queue.then(function () { return send(form, body, body.get('itemId')); });
  });
})();
