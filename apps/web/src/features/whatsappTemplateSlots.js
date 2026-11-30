const VARIABLE = /\{\{([1-9][0-9]{0,1})\}\}/g;
export function variableIndexes(text) {
  if (typeof text !== 'string') return [];
  return Array.from(new Set(Array.from(text.matchAll(VARIABLE), match => Number(match[1]).filter ? match[1] : Number(match[1]))))
    .filter(index => Number.isInteger(index) && index >= 1 && index <= 20);
}
export function slotsFor(components) {
  if (!Array.isArray(components)) return [];
  const slots = [];
  components.forEach(component => {
    const type = String(component?.type || '').toUpperCase();
    if ((type === 'BODY' || type === 'HEADER') && typeof component?.text === 'string') {
      variableIndexes(component.text).forEach(index => slots.push(type + '_' + index));
    }
    if (type === 'BUTTONS' && Array.isArray(component?.buttons)) {
      component.buttons.forEach((button, buttonIndex) => {
        if (String(button?.type || '').toUpperCase() === 'URL' && typeof button?.url === 'string') {
          variableIndexes(button.url).forEach(index => slots.push('BUTTON_' + buttonIndex + '_URL_' + index));
        }
      });
    }
  });
  return Array.from(new Set(slots));
}
export function parseMapping(raw) {
  try {
    const value = typeof raw === 'string' ? JSON.parse(raw) : raw;
    if (!value || typeof value !== 'object' || Array.isArray(value)) return {};
    return Object.fromEntries(Object.entries(value).filter(([,entry]) => typeof entry === 'string'));
  } catch {
    return {};
  }
}
export function previewText(text, slotPrefix, mapping = {}) {
  return String(text ?? '').replace(VARIABLE, (_match, index) => {
    const slot = slotPrefix + '_' + index;
    return '[' + slot + ': ' + (mapping[slot] || 'Sample value ' + index) + ']';
  });
}