// EU member states and their separately coded territories, EEA members and the UK.
const UNSUPPORTED = new Set([
  'AT', 'BE', 'BG', 'CY', 'CZ', 'DE', 'DK', 'EE', 'ES', 'FI', 'FR', 'GR', 'HR', 'HU',
  'IE', 'IT', 'LT', 'LU', 'LV', 'MT', 'NL', 'PL', 'PT', 'RO', 'SE', 'SI', 'SK',
  'AX', 'GF', 'GP', 'MQ', 'RE', 'YT', 'MF', 'IS', 'LI', 'NO', 'GB',
]);

export function salesUnavailable(country) {
  return typeof country === 'string' && UNSUPPORTED.has(country.toUpperCase());
}
