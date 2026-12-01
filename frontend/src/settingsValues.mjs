import { defaultSettings, settingsConstraints } from './generated/settings.mjs';

export function createSettingsAccess(defaults, constraints) {
  function settingValue(values, path) {
    const parts = path.split('.');
    const read = object => parts.reduce((value, part) => value?.[part], object);
    return read(values) ?? read(defaults);
  }

  function settingPatch(path, value) {
    const [group, field] = path.split('.');
    return field ? { [group]: { [field]: value } } : { [group]: value };
  }

  function settingError(field, text, values) {
    const value = Number(text);
    if (!text.trim() || !Number.isFinite(value) || value < field.min || value > field.max || field.integer && !Number.isInteger(value))
      return `${field.label} must be ${field.integer ? 'a whole number ' : ''}between ${field.min} and ${field.max}.`;
    const read = path => path === field.path ? value : settingValue(values, path);
    for (const constraint of constraints)
      if ((constraint.left === field.path || constraint.right === field.path) && read(constraint.left) > read(constraint.right)) return constraint.message;
    return null;
  }
  return { settingValue, settingPatch, settingError };
}

export const { settingValue, settingPatch, settingError } = createSettingsAccess(defaultSettings, settingsConstraints);
