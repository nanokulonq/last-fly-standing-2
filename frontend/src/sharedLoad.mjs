/**
 * Share in-flight and successful resource loads; allow a later call to retry failures.
 * @template T
 * @param {() => Promise<T>} load
 * @returns {() => Promise<T>}
 */
export function sharedLoad(load) {
  /** @type {Promise<T> | undefined} */
  let cached;
  return () => cached ??= Promise.resolve().then(load).catch(error => {
    cached = undefined;
    throw error;
  });
}
