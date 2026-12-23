// Show the result of the last save as a notice: a confirmation fades out on its
// own, an error stays until it is closed.
(function () {
  var SHOW_MS = 30000;
  var FADE_MS = 600;

  // Drop the one-time result from the address, so reloading or sharing the page
  // doesn't repeat it. The #agenda-item-... part stays.
  var url = new URL(window.location.href);
  if (url.searchParams.has('saved') || url.searchParams.has('err')) {
    url.searchParams.delete('saved');
    url.searchParams.delete('err');
    window.history.replaceState(window.history.state, '', url);
  }

  var notice = document.getElementById('agenda-notice');
  if (!notice) {
    return;
  }
  var timer = null;

  function stop() {
    clearTimeout(timer);
    notice.classList.remove('agenda-notice-fading');
  }

  function start() {
    stop();
    if (!notice.dataset.fades || notice.matches(':hover') || notice.contains(document.activeElement)) {
      return;
    }
    timer = setTimeout(function () {
      notice.classList.add('agenda-notice-fading');
      timer = setTimeout(function () { notice.hidden = true; }, FADE_MS);
    }, SHOW_MS);
  }

  notice.querySelector('.aira-toast__dismiss').addEventListener('click', function () {
    stop();
    notice.hidden = true;
  });
  notice.addEventListener('mouseenter', stop);
  notice.addEventListener('mouseleave', start);
  notice.addEventListener('focusin', stop);
  notice.addEventListener('focusout', function () { setTimeout(start, 0); });

  // Revealed after load so screen readers announce it.
  setTimeout(function () {
    notice.hidden = false;
    start();
  }, 100);
})();
