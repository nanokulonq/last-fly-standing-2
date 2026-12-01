/** Fixed in-process registry. Registration happens at module startup, never in a render loop. */
export function viewRegistry(entries) {
  const definitions = new Map();
  for (const definition of entries) {
    if (definitions.has(definition.id)) throw new Error('Duplicate view ID');
    definitions.set(definition.id, Object.freeze(definition));
  }
  return Object.freeze({
    get: id => {
      const definition = definitions.get(id);
      if (!definition) throw new Error(`Unknown view ID: ${id}`);
      return definition;
    },
    has: id => definitions.has(id),
    // Load everything before creating owned views, including on an aborted mount.
    load: () => Promise.all(Array.from(definitions.values(), async definition => {
      const resources = await definition.load();
      return { id: definition.id, create: environment => definition.create(resources, environment) };
    })),
  });
}
