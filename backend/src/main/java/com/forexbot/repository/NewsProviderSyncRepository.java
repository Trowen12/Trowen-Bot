package com.forexbot.repository;

import com.forexbot.entity.NewsProviderSync;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface NewsProviderSyncRepository extends JpaRepository<NewsProviderSync, UUID> {
    List<NewsProviderSync> findTop50ByOrderBySyncedAtDesc();
}
