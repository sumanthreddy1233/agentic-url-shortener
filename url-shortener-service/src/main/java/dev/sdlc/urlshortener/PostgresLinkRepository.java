package dev.sdlc.urlshortener;

import java.net.URI;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
@Profile("infra")
class PostgresLinkRepository implements LinkRepository {
    private final JdbcClient db;
    private final LinkCache cache;

    private final TransactionTemplate transactions;

    PostgresLinkRepository(JdbcClient db, LinkCache cache, TransactionTemplate transactions) {
        this.db = db;
        this.cache = cache;
        this.transactions = transactions;
    }

    @Override
    @Transactional
    public boolean insert(ShortLink link) {
        int rows = db.sql("""
                INSERT INTO shortener.links(code, destination, created_at, expires_at)
                VALUES (?, ?, ?, ?) ON CONFLICT (code) DO NOTHING
                """).params(link.shortCode(), link.originalUrl().toString(), Timestamp.from(link.createdAt()),
                        link.expiresAt() == null ? null : Timestamp.from(link.expiresAt())).update();
        if (rows == 0) return false;
        db.sql("INSERT INTO shortener.creation_outbox(event_id, code, created_at) VALUES (?, ?, ?)")
                .params(UUID.randomUUID(), link.shortCode(), Timestamp.from(link.createdAt())).update();
        return true;
    }

    @Override
    public Optional<ShortLink> find(String code) {
        return read(code, false);
    }

    @Override
    public Optional<ShortLink> lookup(String code) {
        return cache.get(code).or(() -> transactions.execute(status -> {
            // Hold a shared row lock through cache fill so a concurrent DELETE invalidates it last.
            var link = read(code, true);
            link.filter(ShortLink::active).ifPresent(cache::put);
            return link;
        }));
    }

    private Optional<ShortLink> read(String code, boolean lock) {
        String sql = "SELECT * FROM shortener.links WHERE code = ?" + (lock ? " FOR SHARE" : "");
        return db.sql(sql).param(code).query((rs, row) -> {
            var expiry = rs.getTimestamp("expires_at");
            return new ShortLink(code, URI.create(rs.getString("destination")),
                    rs.getTimestamp("created_at").toInstant(), expiry == null ? null : expiry.toInstant(),
                    rs.getBoolean("active"));
        }).optional();
    }

    @Override
    @Transactional
    public boolean deactivate(String code) {
        if (db.sql("UPDATE shortener.links SET active=false WHERE code=?").param(code).update() == 0) {
            return false;
        }
        cache.evict(code);
        return true;
    }
}
