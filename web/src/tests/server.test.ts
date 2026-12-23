import { describe, expect, it } from 'vitest';
import {
  customServerConfig,
  effectiveServerUrl,
  migrateLegacyServerUrl,
  resolveServerConfig,
  serverDisplayLabel,
} from '../lib/serverConfig';
import { classifyRequestError, retryDelayMs } from '../utils/sync';

const CLOUD = 'https://notes.doomtrain.org';

describe('server mode resolution', () => {
  it('migrates legacy stored URLs that meant the default server to cloud mode', () => {
    for (const legacy of ['', '/', '  ', null, undefined, 'https://notes.doomtrain.org', 'https://noteflow.doomtrain.org/', 'notes.doomtrain.org']) {
      expect(migrateLegacyServerUrl(legacy, CLOUD)).toEqual({ mode: 'cloud', customUrl: '' });
    }
  });

  it('migrates any other legacy URL to self-hosted mode', () => {
    expect(migrateLegacyServerUrl('notes.example.com/', CLOUD)).toEqual({ mode: 'custom', customUrl: 'https://notes.example.com' });
    expect(migrateLegacyServerUrl('http://192.168.1.5:8090', CLOUD)).toEqual({ mode: 'custom', customUrl: 'http://192.168.1.5:8090' });
  });

  it('prefers the new mode + custom URL keys over the legacy value', () => {
    expect(resolveServerConfig({ mode: 'cloud', customUrl: 'https://my.host', legacyUrl: 'https://other.host' }, CLOUD)).toEqual({
      mode: 'cloud',
      customUrl: 'https://my.host',
    });
    expect(resolveServerConfig({ mode: 'custom', customUrl: 'my.host' }, CLOUD)).toEqual({ mode: 'custom', customUrl: 'https://my.host' });
    expect(resolveServerConfig({ mode: 'custom', customUrl: '' }, CLOUD)).toEqual({ mode: 'cloud', customUrl: '' });
    expect(resolveServerConfig({ legacyUrl: 'https://other.host' }, CLOUD)).toEqual({ mode: 'custom', customUrl: 'https://other.host' });
    expect(resolveServerConfig({}, CLOUD)).toEqual({ mode: 'cloud', customUrl: '' });
  });

  it('treats a self-hosted entry of the cloud address as cloud mode', () => {
    expect(customServerConfig('https://notes.doomtrain.org/', CLOUD)).toEqual({ mode: 'cloud', customUrl: '' });
    expect(customServerConfig('/', CLOUD)).toEqual({ mode: 'custom', customUrl: '/' });
  });

  it('never exposes the cloud URL in labels', () => {
    expect(serverDisplayLabel({ mode: 'cloud', customUrl: 'https://my.host' })).toBe('NoteFlow Cloud');
    expect(serverDisplayLabel({ mode: 'custom', customUrl: 'https://noteflow.example.com' })).toBe('noteflow.example.com');
    expect(effectiveServerUrl({ mode: 'cloud', customUrl: 'https://my.host' }, CLOUD)).toBe(CLOUD);
    expect(effectiveServerUrl({ mode: 'custom', customUrl: 'https://my.host' }, CLOUD)).toBe('https://my.host');
  });
});

describe('request error classification', () => {
  it('never treats cancelled requests as offline', () => {
    expect(classifyRequestError({ status: 0, isAbort: true, originalError: { name: 'AbortError' } }, true)).toBe('abort');
    expect(classifyRequestError(new DOMException('aborted', 'AbortError'), false)).toBe('abort');
  });

  it('only reports genuine connectivity failures as offline', () => {
    expect(classifyRequestError({ status: 0, isAbort: false, originalError: new TypeError('Failed to fetch') }, true)).toBe('offline');
    expect(classifyRequestError(new TypeError('NetworkError when attempting to fetch resource.'), true)).toBe('offline');
    expect(classifyRequestError({ status: 0, isAbort: true, originalError: { name: 'TimeoutError' } }, true)).toBe('offline');
    expect(classifyRequestError({ status: 404, isAbort: false }, false)).toBe('http');
    expect(classifyRequestError({ status: 500, isAbort: false }, true)).toBe('http');
  });

  it('backs off 5s → 10s → 20s → … capped at 60s', () => {
    expect([0, 1, 2, 3, 4, 9].map(retryDelayMs)).toEqual([5000, 10000, 20000, 40000, 60000, 60000]);
  });
});
