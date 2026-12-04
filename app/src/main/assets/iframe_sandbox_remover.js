// Iframe sandbox remover: media players refuse to play inside a sandboxed iframe
// ("remove sandbox attributes on the iframe tag" / "sandbox detected").
//
// Registered through WebViewCompat.addDocumentStartJavaScript() for "*" (all frames) when
// playback-critical injection is on, so it runs before any page script in the top document
// and in cross-origin player iframes alike, and strips the sandbox attribute off every
// iframe — letting embedded players run in an ordinary, fully privileged frame.
//
// Timing matters more than the strip itself: a frame's origin is fixed when its document is
// created, and removing `sandbox` afterwards only changes the frame policy, never the
// committed (opaque) origin. A player loaded into a sandboxed frame therefore still sees
// `document.domain === ""` and keeps refusing to play even though the attribute is gone.
// So the attribute is dropped *before* the frame navigates: on the DOM insertion methods for
// script-built frames, and by reloading parser-inserted frames after stripping them.
(function () {
  "use strict";
  try {
    if (window.__tvbroIframeSandboxRemover) return;
    window.__tvbroIframeSandboxRemover = true;

    function stripSandbox(iframe) {
      try {
        if (!iframe || iframe.tagName !== "IFRAME" || iframe.getAttribute("sandbox") == null) return false;
        iframe.removeAttribute("sandbox");
        return true;
      } catch (e) {
        return false;
      }
    }

    function stripTree(root) {
      try {
        if (!root || root.nodeType !== 1) return;
        stripSandbox(root);
        var frames = root.querySelectorAll ? root.querySelectorAll("iframe") : [];
        for (var i = 0; i < frames.length; i++) stripSandbox(frames[i]);
      } catch (e) {}
    }

    function scrubBeforeInsert(node) {
      try {
        if (node && node.nodeType === 1) stripTree(node);
      } catch (e) {}
    }

    // Script-built players are the common case: strip before the frame is connected, so the
    // navigation starts with no sandbox policy at all. Patching the insertion methods covers
    // both `setAttribute("sandbox", ...)` and `iframe.sandbox.add(...)`, whichever runs first.
    try {
      var proto = Node.prototype;
      var appendChild = proto.appendChild;
      proto.appendChild = function (node) {
        scrubBeforeInsert(node);
        return appendChild.call(this, node);
      };
      var insertBefore = proto.insertBefore;
      proto.insertBefore = function (node, ref) {
        scrubBeforeInsert(node);
        return insertBefore.call(this, node, ref);
      };
      var replaceChild = proto.replaceChild;
      proto.replaceChild = function (node, old) {
        scrubBeforeInsert(node);
        return replaceChild.call(this, node, old);
      };
    } catch (e) {}

    // Belt and braces for attributes set after the element was created: the attribute never
    // reaches the DOM, so no frame policy is ever derived from it.
    try {
      var elementProto = Element.prototype;
      var setAttribute = elementProto.setAttribute;
      elementProto.setAttribute = function (name, value) {
        try {
          if (this && this.tagName === "IFRAME" && String(name).toLowerCase() === "sandbox") return;
        } catch (e) {}
        return setAttribute.apply(this, arguments);
      };
      var setAttributeNS = elementProto.setAttributeNS;
      elementProto.setAttributeNS = function (ns, name, value) {
        try {
          if (this && this.tagName === "IFRAME" && String(name).toLowerCase().split(":").pop() === "sandbox") return;
        } catch (e) {}
        return setAttributeNS.apply(this, arguments);
      };
    } catch (e) {}

    var reloaded = typeof WeakSet === "function" ? new WeakSet() : null;

    function reloadFrame(iframe) {
      try {
        if (!iframe || iframe.tagName !== "IFRAME") return;
        if (reloaded) {
          if (reloaded.has(iframe)) return;
          reloaded.add(iframe);
        }
        if (iframe.hasAttribute("srcdoc")) {
          var srcdoc = iframe.getAttribute("srcdoc");
          iframe.srcdoc = srcdoc;
        } else if (iframe.src) {
          iframe.src = iframe.src;
        }
      } catch (e) {}
    }

    function onStripped(iframe) {
      // The frame was already connected (parser-inserted, or sandboxed after load) and its
      // opaque origin is committed: re-navigate it now that the policy attribute is gone.
      if (iframe && iframe.isConnected) reloadFrame(iframe);
    }

    // Parser-inserted frames cannot be intercepted from JS (the parser never calls our
    // patched methods), so strip as soon as the observer sees the element and reload it.
    try {
      new MutationObserver(function (records) {
        for (var i = 0; i < records.length; i++) {
          var record = records[i];
          if (record.type === "attributes") {
            if (stripSandbox(record.target)) onStripped(record.target);
            continue;
          }
          for (var j = 0; j < record.addedNodes.length; j++) {
            var node = record.addedNodes[j];
            if (!node || node.nodeType !== 1) continue;
            if (stripSandbox(node)) onStripped(node);
            var nested = node.querySelectorAll ? node.querySelectorAll("iframe[sandbox]") : [];
            for (var k = 0; k < nested.length; k++) {
              if (stripSandbox(nested[k])) onStripped(nested[k]);
            }
          }
        }
      }).observe(document, { childList: true, subtree: true, attributes: true, attributeFilter: ["sandbox"] });
    } catch (e) {}

    function sweep() {
      try {
        var frames = document.querySelectorAll("iframe[sandbox]");
        for (var i = 0; i < frames.length; i++) {
          if (stripSandbox(frames[i])) onStripped(frames[i]);
        }
      } catch (e) {}
    }

    if (document.readyState === "loading") {
      document.addEventListener("DOMContentLoaded", sweep, { once: true });
    }
    sweep();

    // Frame-retry bridge. Android WebView sends `X-Requested-With: <app id>` on every request and
    // some sites answer embedded players with 403 because of it; the app cannot remove the header,
    // but it can re-fetch the frame document itself (see FrameRequestProxy). The app broadcasts a
    // retry from the top frame, which reaches the player's parent frame only through this
    // per-frame listener: each frame re-posts to its children and re-navigates the iframe whose
    // host belongs to the blocked site.
    function hostMatches(host, site) {
      return host === site || host.length > site.length && host.slice(-site.length - 1) === "." + site;
    }

    function retryOwnFrame(iframe, site) {
      try {
        if (!iframe || !iframe.src || iframe.getAttribute("data-tvbro-retried") != null) return;
        var host = new URL(iframe.src, document.baseURI).hostname.toLowerCase();
        if (!hostMatches(host, site)) return;
        iframe.setAttribute("data-tvbro-retried", "");
        iframe.src = iframe.src;
      } catch (e) {}
    }

    function handleFrameRetry(value) {
      var site = String(value || "").toLowerCase();
      if (!/^[a-z0-9.-]+$/.test(site)) return;
      var frames = document.querySelectorAll("iframe");
      for (var i = 0; i < frames.length; i++) {
        retryOwnFrame(frames[i], site);
        try {
          frames[i].contentWindow.postMessage({ __tvbroFrameRetry: site }, "*");
        } catch (e) {}
      }
    }

    try {
      window.addEventListener("message", function (event) {
        var data = event && event.data;
        if (!data || typeof data !== "object" || !data.__tvbroFrameRetry) return;
        handleFrameRetry(data.__tvbroFrameRetry);
      });
    } catch (e) {}
  } catch (e) {}
})();
