// KaTeX 0.19.1, npm distribution. Only the WOFF2 fonts are needed on Android.
let result = null;
let generation = 0;
function typeset(tex, display, pixels, viewWidth) {
  const id = ++generation;
  result = null;
  const node = document.getElementById("math");
  // Account for the actual WebView zoom, including Android density overrides.
  const scale = viewWidth / (window.visualViewport?.width || window.innerWidth);
  node.style.fontSize = (pixels / scale) + "px";
  try {
    katex.render(tex, node, {
      displayMode: display, trust: false, output: "html", throwOnError: true,
      strict: "ignore", maxSize: 20, maxExpand: 500
    });
    node.getBoundingClientRect();
    document.fonts.ready.then(() => {
      if (generation !== id) return;
      const box = node.getBoundingClientRect();
      result = [Math.ceil(box.width * scale), Math.ceil(box.height * scale)];
    });
  } catch (_) {
    result = false;
  }
}
