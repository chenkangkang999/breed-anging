let observer
const reducedMotion = '(prefers-reduced-motion: reduce)'

function showImmediately(element) {
  observer?.unobserve(element)
  delete element.dataset.scrollArrival
  element.removeEventListener('animationend', finishReveal)
  element.removeEventListener('animationcancel', finishReveal)
  element.removeEventListener('focusin', revealFocusedContent)
}

function revealFocusedContent(event) {
  showImmediately(event.currentTarget)
}

function finishReveal(event) {
  if (event.target === event.currentTarget && event.animationName === 'workspace-scroll-in') {
    showImmediately(event.currentTarget)
  }
}

function updateVisibility(entries) {
  const prefersStill = window.matchMedia(reducedMotion).matches

  for (const entry of entries) {
    const element = entry.target
    const state = element.dataset.scrollArrival
    if (!element.isConnected || (state !== 'tracking' && state !== 'pending')) continue

    if (prefersStill || element.matches(':focus-within')) {
      showImmediately(element)
      continue
    }

    if (!entry.isIntersecting) {
      element.dataset.scrollArrival = 'pending'
      continue
    }

    // The first observer result keeps content already on screen instantly readable.
    if (state === 'tracking') {
      showImmediately(element)
      continue
    }

    observer.unobserve(element)
    element.dataset.scrollArrival = 'entering'
    element.addEventListener('animationend', finishReveal)
    element.addEventListener('animationcancel', finishReveal)
  }
}

export default {
  mounted(element, { value: delay = 0 }) {
    if (!('IntersectionObserver' in window) || window.matchMedia(reducedMotion).matches) return

    element.dataset.scrollArrival = 'tracking'
    if (delay) element.style.setProperty('--arrival-delay', `${delay}ms`)
    element.addEventListener('focusin', revealFocusedContent)
    observer ??= new IntersectionObserver(updateVisibility)
    observer.observe(element)
  },
  unmounted(element) {
    showImmediately(element)
  },
}
