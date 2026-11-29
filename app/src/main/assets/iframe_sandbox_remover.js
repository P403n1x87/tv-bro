// Iframe sandbox remover: media players refuse to play inside a sandboxed iframe
// ("remove sandbox attributes on the iframe tag" / "sandbox detected").
//
// Registered through WebViewCompat.addDocumentStartJavaScript() for "*" (all frames) when
// playback-critical injection is on, so it runs before any page script in the top document
// and in cross-origin player iframes alike, and strips the sandbox attribute off every
// iframe — letting embedded players run in an ordinary, fully privileged frame.
(function () {
  "use strict";
  try {
    if (window.__tvbroIframeSandboxRemover) return;
    window.__tvbroIframeSandboxRemover = true;

    function stripSandbox(iframe) {
      try {
        if (!iframe || iframe.getAttribute("sandbox") == null) return;
        iframe.removeAttribute("sandbox");
      } catch (e) {}
    }

    function sweep() {
      try {
        var frames = document.querySelectorAll("iframe");
        for (var i = 0; i < frames.length; i++) stripSandbox(frames[i]);
      } catch (e) {}
    }

    var scheduled = false;
    function schedule() {
      if (scheduled) return;
      scheduled = true;
      setTimeout(function () { scheduled = false; sweep(); }, 120);
    }

    // Catches iframes created (or sandboxed) after this script ran, including the ones page
    // scripts build for their players.
    try {
      new MutationObserver(schedule).observe(document, { childList: true, subtree: true, attributes: true, attributeFilter: ["sandbox"] });
    } catch (e) {}

    // Safety net for late insertions and sweeps that missed the observer.
    setInterval(sweep, 2000);

    if (document.readyState === "loading") {
      document.addEventListener("DOMContentLoaded", sweep, { once: true });
    }
    schedule();
  } catch (e) {}
})();
