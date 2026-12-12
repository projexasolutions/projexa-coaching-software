export function variableIndexes(text: string): number[];
export function slotsFor(components: any[]): string[];
export function parseMapping(raw: any): Record<string,string>;
export function previewText(text: string, slotPrefix: string, mapping?: Record<string,string>): string;