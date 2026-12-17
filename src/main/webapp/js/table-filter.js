/*
 * Filters a table's rows as you type. Markup:
 *   <input type="search" data-table-filter="TABLE_ID" data-filter-status="STATUS_ID">
 *   <table id="TABLE_ID"> ... <tr data-filter-text="words to match"> ...
 *   <tr data-filter-empty hidden> shown when nothing matches (optional)
 * Rows without data-filter-text are matched on their text. The status element, if any,
 * gets "N of M shown" while filtering.
 */
(function () {
  'use strict';

  var inputs = document.querySelectorAll('input[data-table-filter]');
  Array.prototype.forEach.call(inputs, function (input) {
    var table = document.getElementById(input.getAttribute('data-table-filter'));
    if (!table || !table.tBodies.length) {
      return;
    }
    var status = document.getElementById(input.getAttribute('data-filter-status') || '');
    var initialStatus = status ? status.textContent : '';
    var emptyRow = table.tBodies[0].querySelector('tr[data-filter-empty]');
    var rows = Array.prototype.filter.call(table.tBodies[0].rows, function (row) {
      return !row.hasAttribute('data-filter-empty');
    });

    function apply() {
      var words = input.value.toLowerCase().split(/\s+/).filter(function (word) {
        return word.length > 0;
      });
      var shown = 0;
      rows.forEach(function (row) {
        var text = (row.getAttribute('data-filter-text') || row.textContent).toLowerCase();
        var match = words.every(function (word) {
          return text.indexOf(word) !== -1;
        });
        row.hidden = !match;
        if (match) {
          shown++;
        }
      });
      if (emptyRow) {
        emptyRow.hidden = shown > 0;
      }
      if (status) {
        status.textContent = words.length ? shown + ' of ' + rows.length + ' shown' : initialStatus;
      }
    }

    input.addEventListener('input', apply);
    input.addEventListener('keydown', function (event) {
      if (event.key === 'Escape' && input.value) {
        input.value = '';
        apply();
      }
    });
    apply();
  });
})();
