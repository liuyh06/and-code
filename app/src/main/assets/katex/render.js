// KaTeX 0.19.1, npm distribution. Only the WOFF2 fonts are needed on Android.
let result = null;
let generation = 0;
function typeset(tex, display, pixels) {
  const id = ++generation;
  result = null;
  const node = document.getElementById("math");
  node.style.fontSize = (pixels / devicePixelRatio) + "px";
  try {
    katex.render(tex, node, {
      displayMode: display, trust: false, output: "html", throwOnError: true,
      strict: "ignore", maxSize: 20, maxExpand: 500
    });
    node.getBoundingClientRect();
    document.fonts.ready.then(() => {
      if (generation !== id) return;
      const box = node.getBoundingClientRect();
      result = [Math.ceil(box.width * devicePixelRatio), Math.ceil(box.height * devicePixelRatio)];
    });
  } catch (_) {
    result = false;
  }
}
