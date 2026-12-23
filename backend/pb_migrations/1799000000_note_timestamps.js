/// <reference path="../pb_data/types.d.ts" />
// Adds created/updated autodate fields to notes and sections (the original NoteFlow schema had none)
// and backfills existing rows so every client can show and sort by real timestamps.
migrate(
  (app) => {
    const now = new Date().toISOString().replace('T', ' ');
    for (const name of ['notes', 'sections']) {
      let collection;
      try {
        collection = app.findCollectionByNameOrId(name);
      } catch (_) {
        continue; // fresh install: setup-pb.mjs creates the collection with these fields
      }
      let changed = false;
      if (!collection.fields.getByName('created')) {
        collection.fields.add(new AutodateField({ name: 'created', onCreate: true, onUpdate: false }));
        changed = true;
      }
      if (!collection.fields.getByName('updated')) {
        collection.fields.add(new AutodateField({ name: 'updated', onCreate: true, onUpdate: true }));
        changed = true;
      }
      if (changed) app.save(collection);

      app.db().newQuery(`UPDATE ${name} SET created = {:now} WHERE created IS NULL OR created = ''`).bind({ now }).execute();
      app.db().newQuery(`UPDATE ${name} SET updated = {:now} WHERE updated IS NULL OR updated = ''`).bind({ now }).execute();
    }
  },
  (_app) => {
    // Timestamps are additive; nothing to roll back.
  }
);
