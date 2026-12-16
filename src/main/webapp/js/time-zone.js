/*
 * The time zone line on meeting pages (TimeZoneLine.java): opens the picker,
 * filters it as you type, and, when no zone is set yet, reports the browser's
 * zone once and reloads to show times in it.
 */
(function () {
  'use strict';

  var line = document.querySelector('[data-tz-line]');
  if (!line) {
    return;
  }
  var dialog = document.getElementById('tz-picker');
  var select = dialog ? dialog.querySelector('[data-tz-select]') : null;
  var filter = dialog ? dialog.querySelector('[data-tz-filter]') : null;

  document.querySelectorAll('[data-tz-open]').forEach(function (button) {
    button.addEventListener('click', function () {
      if (!dialog || typeof dialog.showModal !== 'function') {
        return;
      }
      if (filter) {
        filter.value = '';
        applyFilter('');
      }
      dialog.showModal();
      if (filter) {
        filter.focus();
      }
    });
  });

  if (dialog) {
    var close = dialog.querySelector('[data-tz-close]');
    if (close) {
      close.addEventListener('click', function () {
        dialog.close();
      });
    }
  }

  function applyFilter(text) {
    if (!select) {
      return;
    }
    var words = text.toLowerCase().replace(/_/g, ' ').split(/\s+/).filter(Boolean);
    var firstVisible = null;
    Array.prototype.forEach.call(select.options, function (option) {
      var haystack = (option.text + ' ' + option.value).toLowerCase().replace(/_/g, ' ');
      var match = words.every(function (word) { return haystack.indexOf(word) >= 0; });
      option.hidden = !match;
      option.disabled = !match;
      if (match && !firstVisible) {
        firstVisible = option;
      }
    });
    Array.prototype.forEach.call(select.querySelectorAll('optgroup'), function (group) {
      group.hidden = !Array.prototype.some.call(group.children, function (o) { return !o.hidden; });
    });
    if (words.length && firstVisible && (select.selectedIndex < 0 || select.options[select.selectedIndex].hidden)) {
      firstVisible.selected = true;
    }
  }

  if (filter) {
    filter.addEventListener('input', function () {
      applyFilter(filter.value);
    });
    filter.addEventListener('keydown', function (event) {
      if (event.key === 'ArrowDown' && select) {
        event.preventDefault();
        select.focus();
      }
    });
  }

  if (line.hasAttribute('data-tz-detect')) {
    var zone = null;
    try {
      zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    } catch (e) {
      zone = null;
    }
    var tried = false;
    try {
      tried = window.sessionStorage.getItem('interophub.tzDetectTried') === '1';
      window.sessionStorage.setItem('interophub.tzDetectTried', '1');
    } catch (e) {
      tried = true;
    }
    if (zone && !tried && window.fetch) {
      var body = new URLSearchParams();
      body.set('timezoneId', zone);
      body.set('detected', '1');
      body.set('csrfToken', line.getAttribute('data-csrf') || '');
      fetch(line.getAttribute('data-tz-url'), {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: body.toString()
      }).then(function (response) {
        if (response.status === 204) {
          window.location.reload();
        }
      }).catch(function () {});
    }
  }
})();
