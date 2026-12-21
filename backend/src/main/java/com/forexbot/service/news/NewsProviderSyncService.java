package com.forexbot.service.news;

import com.forexbot.entity.NewsProviderSync;
import com.forexbot.repository.NewsProviderSyncRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/** Persists per-provider synchronization outcomes for durability/audit. */
@Service
public class NewsProviderSyncService {
    private final NewsProviderSyncRepository repository;

    public NewsProviderSyncService(NewsProviderSyncRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void record(String provider, String status, int ingested,
                       String error, Instant at) {
        NewsProviderSync sync = new NewsProviderSync();
        sync.setId(UUID.randomUUID());
        sync.setProvider(provider);
        sync.setStatus(status);
        sync.setIngestedCount(ingested);
        sync.setError(error);
        sync.setSyncedAt(at);
        repository.save(sync);
    }
}
