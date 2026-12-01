/*
 * Universal person picker (docs/tasks/universal-person-picker.md, Section 6).
 * Markup comes from PersonPickerRenderer. Chosen people are written into the
 * surrounding form as hidden person.N.* fields, read on the server by
 * PersonPicker.parse.
 */
(function () {
  'use strict';

  var counter = 0;

  function looksLikeEmail(value) {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value || '');
  }

  function confirmText(name, space) {
    return 'This gives ' + (name || 'this person') + ' access to the entire ' + (space || 'private') +
      ' topic space, not just this topic.';
  }

  document.querySelectorAll('[data-person-picker]').forEach(function (root) {
    var input = root.querySelector('[data-picker-query]');
    var popover = root.querySelector('[data-picker-popover]');
    var list = root.querySelector('[data-picker-list]');
    var status = root.querySelector('[data-picker-status]');
    var chosen = root.querySelector('[data-picker-chosen]');
    var fresh = root.querySelector('[data-picker-new]');
    var url = root.getAttribute('data-search-url');
    var multiple = root.hasAttribute('data-multiple');
    var spaceName = root.getAttribute('data-space-name');
    var newAccess = root.getAttribute('data-new-access') || 'MEMBER';
    var form = root.closest('form');
    if (!input || !popover || !list || !chosen || !url) {
      return;
    }

    var timer = null;
    var options = [];
    var active = -1;
    var lastQuery = '';
    var request = 0;

    function say(text) {
      if (status) {
        status.textContent = text || '';
      }
    }

    function close() {
      popover.hidden = true;
      input.setAttribute('aria-expanded', 'false');
      input.removeAttribute('aria-activedescendant');
      list.innerHTML = '';
      options = [];
      active = -1;
    }

    function keyOf(person) {
      if (person.userId) {
        return 'u:' + person.userId;
      }
      return 'e:' + String(person.email || '').trim().toLowerCase();
    }

    function isChosen(person) {
      var key = keyOf(person);
      var email = 'e:' + String(person.email || '').trim().toLowerCase();
      return Array.prototype.some.call(chosen.querySelectorAll('[data-picked]'), function (row) {
        var rowKey = row.getAttribute('data-picked');
        return rowKey === key || (person.email && row.getAttribute('data-email') === email);
      });
    }

    function hidden(row, n, name, value) {
      var field = document.createElement('input');
      field.type = 'hidden';
      field.name = 'person.' + n + '.' + name;
      field.value = value == null ? '' : String(value);
      row.appendChild(field);
    }

    function addChosen(person, access) {
      if (isChosen(person)) {
        say((person.name || person.email) + ' is already in the list.');
        return;
      }
      if (!multiple) {
        chosen.innerHTML = '';
      }
      var n = counter++;
      var row = document.createElement('div');
      row.className = 'aira-stack aira-stack--compact';
      row.setAttribute('data-picked', keyOf(person));
      row.setAttribute('data-email', 'e:' + String(person.email || '').trim().toLowerCase());

      var line = document.createElement('div');
      line.className = 'aira-cluster';
      var name = document.createElement('strong');
      name.textContent = person.name || person.email;
      line.appendChild(name);
      var meta = [person.email, person.organization].concat(person.signals || []).filter(Boolean).join(' · ');
      if (meta) {
        var detail = document.createElement('span');
        detail.className = 'aira-meta';
        detail.textContent = meta;
        line.appendChild(detail);
      }
      var remove = document.createElement('button');
      remove.type = 'button';
      remove.className = 'aira-button aira-button--ghost aira-button--small';
      remove.textContent = 'Remove';
      remove.setAttribute('aria-label', 'Remove ' + (person.name || person.email));
      remove.addEventListener('click', function () {
        row.remove();
        say((person.name || person.email) + ' removed.');
        input.focus();
      });
      line.appendChild(remove);
      row.appendChild(line);

      hidden(row, n, 'userId', person.userId || '');
      hidden(row, n, 'email', person.email || '');
      hidden(row, n, 'firstName', person.firstName || '');
      hidden(row, n, 'lastName', person.lastName || '');
      hidden(row, n, 'organization', person.organization || '');

      if (access === 'CONFIRM') {
        var label = document.createElement('label');
        label.className = 'aira-radio';
        var box = document.createElement('input');
        box.type = 'checkbox';
        box.name = 'person.' + n + '.spaceConfirm';
        box.value = '1';
        box.required = true;
        label.appendChild(box);
        label.appendChild(document.createTextNode(' ' + confirmText(person.name || person.email, spaceName)));
        row.appendChild(label);
      }
      chosen.appendChild(row);
      say((person.name || person.email) + (multiple ? ' added to the list.' : ' chosen.'));
    }

    function option(index, title, meta, disabled, action, onPick) {
      var button = document.createElement('button');
      button.type = 'button';
      button.id = input.id + '-opt-' + index;
      button.setAttribute('role', 'option');
      button.setAttribute('aria-selected', 'false');
      button.className = 'aira-search-option' + (action ? ' aira-search-option--action' : '');
      if (disabled) {
        button.setAttribute('aria-disabled', 'true');
      }
      var titleSpan = document.createElement('span');
      titleSpan.className = 'aira-search-option__title';
      titleSpan.textContent = title;
      button.appendChild(titleSpan);
      if (meta) {
        var metaSpan = document.createElement('span');
        metaSpan.className = 'aira-search-option__meta';
        metaSpan.textContent = meta;
        button.appendChild(metaSpan);
      }
      button.addEventListener('mousedown', function (event) {
        event.preventDefault(); // keep focus in the input
      });
      button.addEventListener('click', function () {
        if (!disabled) {
          onPick();
        }
      });
      list.appendChild(button);
      options.push({ el: button, disabled: disabled, pick: onPick });
    }

    function pickHit(hit) {
      addChosen({
        userId: hit.userId,
        email: hit.email,
        firstName: hit.firstName,
        lastName: hit.lastName,
        organization: hit.organization,
        name: hit.name,
        signals: hit.spaceAccess === 'CONFIRM' ? [] : hit.signals
      }, hit.spaceAccess);
      input.value = '';
      close();
      input.focus();
    }

    function render(results, query) {
      list.innerHTML = '';
      options = [];
      active = -1;
      results.forEach(function (hit, i) {
        var blocked = hit.spaceAccess === 'BLOCKED' && !hit.alreadyIn;
        var disabled = Boolean(hit.alreadyIn) || blocked;
        var notes = [hit.email, hit.organization, hit.alreadyIn || hit.sourceLabel].concat(hit.signals || []);
        option(i, hit.name || hit.email || 'Person', notes.filter(Boolean).join(' · '), disabled, false,
          function () { pickHit(hit); });
      });
      option(results.length, 'Someone else…', 'Enter their email and name; they will be invited', false, true,
        function () { showNew(query); });
      popover.hidden = false;
      input.setAttribute('aria-expanded', 'true');
      say(results.length === 0 ? 'No matches. Choose "Someone else" to enter them.'
        : results.length + (results.length === 1 ? ' match.' : ' matches.'));
    }

    function setActive(index) {
      options.forEach(function (opt, i) {
        opt.el.setAttribute('aria-selected', i === index ? 'true' : 'false');
      });
      active = index;
      if (index >= 0 && options[index]) {
        input.setAttribute('aria-activedescendant', options[index].el.id);
        options[index].el.scrollIntoView({ block: 'nearest' });
      } else {
        input.removeAttribute('aria-activedescendant');
      }
    }

    function move(step) {
      if (!options.length) {
        return;
      }
      var i = active;
      for (var tries = 0; tries < options.length; tries++) {
        i = (i + step + options.length) % options.length;
        if (!options[i].disabled) {
          setActive(i);
          return;
        }
      }
    }

    function newField(key) {
      return fresh ? fresh.querySelector('[data-picker-new-field="' + key + '"]') : null;
    }

    function showNew(query) {
      close();
      if (!fresh) {
        return;
      }
      if (newAccess === 'BLOCKED') {
        say('This topic is in a private topic space. Ask a space admin to add someone new.');
        return;
      }
      fresh.hidden = false;
      ['email', 'firstName', 'lastName', 'organization'].forEach(function (key) {
        newField(key).value = '';
      });
      var q = (query || '').trim();
      if (looksLikeEmail(q)) {
        newField('email').value = q;
        newField('firstName').focus();
      } else {
        var parts = q.split(/\s+/).filter(Boolean);
        if (parts.length > 1) {
          newField('firstName').value = parts.slice(0, -1).join(' ');
          newField('lastName').value = parts[parts.length - 1];
        } else if (parts.length === 1) {
          newField('firstName').value = parts[0];
        }
        newField('email').focus();
      }
    }

    function addNew() {
      var email = newField('email').value.trim();
      if (!looksLikeEmail(email)) {
        say('Enter a valid email address for the new person.');
        newField('email').focus();
        return false;
      }
      var first = newField('firstName').value.trim();
      var last = newField('lastName').value.trim();
      addChosen({
        userId: null,
        email: email,
        firstName: first,
        lastName: last,
        organization: newField('organization').value.trim(),
        name: (first + ' ' + last).trim() || email,
        signals: ['Will be invited']
      }, newAccess);
      fresh.hidden = true;
      input.value = '';
      input.focus();
      return true;
    }

    if (fresh) {
      fresh.querySelector('[data-picker-new-add]').addEventListener('click', addNew);
      fresh.querySelector('[data-picker-new-cancel]').addEventListener('click', function () {
        fresh.hidden = true;
        input.focus();
      });
      fresh.addEventListener('keydown', function (event) {
        if (event.key === 'Enter' && event.target.tagName === 'INPUT') {
          event.preventDefault();
          addNew();
        }
      });
    }

    function search(query) {
      var ticket = ++request;
      fetch(url + '&q=' + encodeURIComponent(query), { headers: { Accept: 'application/json' }, credentials: 'same-origin' })
        .then(function (response) { return response.json(); })
        .then(function (payload) {
          if (ticket === request && input.value.trim() === query) {
            render(payload.results || [], query);
          }
        })
        .catch(function () {
          close();
          say('Search is not available right now.');
        });
    }

    input.addEventListener('input', function () {
      window.clearTimeout(timer);
      var query = input.value.trim();
      lastQuery = query;
      if (query.length < 2) {
        close();
        say('');
        return;
      }
      timer = window.setTimeout(function () { search(query); }, 200);
    });

    input.addEventListener('keydown', function (event) {
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        if (popover.hidden && lastQuery.length >= 2) {
          search(lastQuery);
        } else {
          move(1);
        }
      } else if (event.key === 'ArrowUp') {
        event.preventDefault();
        move(-1);
      } else if (event.key === 'Enter') {
        if (!popover.hidden) {
          event.preventDefault();
          if (active >= 0 && options[active] && !options[active].disabled) {
            options[active].pick();
          } else if (options.length) {
            move(1);
          }
        } else if (input.value.trim()) {
          event.preventDefault(); // don't submit the form with a half-typed search
        }
      } else if (event.key === 'Escape') {
        if (!popover.hidden) {
          event.preventDefault();
          close();
        }
      } else if (event.key === 'Backspace' && input.value === '' && multiple) {
        var rows = chosen.querySelectorAll('[data-picked]');
        if (rows.length) {
          var last = rows[rows.length - 1];
          say(last.querySelector('strong').textContent + ' removed.');
          last.remove();
        }
      }
    });

    input.addEventListener('blur', function () {
      window.setTimeout(function () {
        if (!root.contains(document.activeElement)) {
          close();
        }
      }, 150);
    });

    if (form) {
      form.addEventListener('submit', function (event) {
        if (fresh && !fresh.hidden && newField('email').value.trim()) {
          if (!addNew()) {
            event.preventDefault();
            return;
          }
        }
        if (!chosen.querySelector('[data-picked]')) {
          event.preventDefault();
          say('Choose at least one person first.');
          input.focus();
        }
      });
    }
  });
})();
