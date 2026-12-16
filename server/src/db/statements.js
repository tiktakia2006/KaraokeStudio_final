export class StatementCache {
  constructor(db, limit = 128) {
    this.db = db;
    this.limit = limit;
    this.items = new Map();
    this.hits = 0;
    this.misses = 0;
  }

  get(sql) {
    const cached = this.items.get(sql);
    if (cached) {
      this.items.delete(sql);
      this.items.set(sql, cached);
      this.hits += 1;
      return cached;
    }
    this.misses += 1;
    const statement = this.db.prepare(sql);
    this.items.set(sql, statement);
    if (this.items.size > this.limit) this.items.delete(this.items.keys().next().value);
    return statement;
  }

  stats() {
    return { size: this.items.size, limit: this.limit, hits: this.hits, misses: this.misses };
  }

  clear() {
    this.items.clear();
  }
}
