// Remember which <details data-fold="..."> sections are open, one setting for all
// meetings. Loaded right after the sections it opens, so the page doesn't jump.
(function () {
  var PREFIX = 'interophub.agenda.fold.';
  var folds = document.querySelectorAll('details[data-fold]');

  function saved(key) {
    try {
      return localStorage.getItem(PREFIX + key);
    } catch (e) {
      return null;
    }
  }

  // A save comes back at a section inside a fold: show it, without changing the
  // remembered setting.
  function openForAnchor() {
    var target = window.location.hash && document.getElementById(window.location.hash.slice(1));
    var fold = target && target.closest('details[data-fold]');
    if (fold && !fold.open) {
      fold.open = true;
      target.scrollIntoView();
    }
  }

  folds.forEach(function (fold) {
    fold.open = saved(fold.dataset.fold) === 'open';
    // The click, not the toggle event: only the reader's own choice is remembered.
    fold.querySelector('summary').addEventListener('click', function (event) {
      if (event.target.closest('a, button')) {
        return;
      }
      try {
        localStorage.setItem(PREFIX + fold.dataset.fold, fold.open ? 'closed' : 'open');
      } catch (e) {
        // Without storage the section still folds; it just isn't remembered.
      }
    });
  });
  openForAnchor();
  window.addEventListener('hashchange', openForAnchor);

  // Print everything, folded or not.
  var openedToPrint = [];
  window.addEventListener('beforeprint', function () {
    document.querySelectorAll('details[data-fold], details[data-fold] details').forEach(function (details) {
      if (!details.open) {
        details.open = true;
        openedToPrint.push(details);
      }
    });
  });
  window.addEventListener('afterprint', function () {
    openedToPrint.forEach(function (details) { details.open = false; });
    openedToPrint = [];
  });
})();
