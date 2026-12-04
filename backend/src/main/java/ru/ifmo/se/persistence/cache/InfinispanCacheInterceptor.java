package ru.ifmo.se.persistence.cache;

import org.eclipse.persistence.descriptors.ClassDescriptor;
import org.eclipse.persistence.internal.identitymaps.CacheKey;
import org.eclipse.persistence.internal.identitymaps.IdentityMap;
import org.eclipse.persistence.internal.sessions.AbstractSession;
import org.eclipse.persistence.sessions.interceptors.CacheInterceptor;
import org.eclipse.persistence.sessions.interceptors.CacheKeyInterceptor;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public final class InfinispanCacheInterceptor extends CacheInterceptor {
    private final L2CacheLogger statistics;

    public InfinispanCacheInterceptor(IdentityMap targetIdentityMap, AbstractSession interceptedSession) {
        super(targetIdentityMap, interceptedSession);
        AbstractSession rootSession = interceptedSession.getRootSession(null);
        this.statistics = (L2CacheLogger) rootSession.getProperty(L2CacheLogger.class.getName());
    }

    @Override
    protected CacheKeyInterceptor createCacheKeyInterceptor(CacheKey wrappedCacheKey) {
        return new CacheKeyInterceptor(wrappedCacheKey);
    }

    @Override
    public Object get(Object primaryKey) {
        Object entity = super.get(primaryKey);
        return statistics.recordValue(targetIdentityMap.getDescriptorClass(), primaryKey, entity);
    }

    @Override
    public CacheKey getCacheKey(Object primaryKey, boolean forCreate) {
        CacheKey cacheKey = super.getCacheKey(primaryKey, forCreate);
        if (!forCreate && primaryKey != null) {
            statistics.recordKey(targetIdentityMap.getDescriptorClass(), primaryKey, cacheKey);
        }
        return cacheKey;
    }

    @Override
    public Map<Object, Object> getAllFromIdentityMapWithEntityPK(
            Object[] pkList, ClassDescriptor descriptor, AbstractSession session) {
        if (pkList == null || pkList.length == 0) {
            return Collections.emptyMap();
        }
        Map<Object, Object> result = new HashMap<>(pkList.length);
        for (Object primaryKey : pkList) {
            if (primaryKey == null) {
                continue;
            }
            Object cached = get(primaryKey);
            if (cached != null) {
                result.put(primaryKey, cached);
            }
        }
        return result;
    }

    @Override
    public Map<Object, CacheKey> getAllCacheKeysFromIdentityMapWithEntityPK(
            Object[] pkList, ClassDescriptor descriptor, AbstractSession session) {
        if (pkList == null || pkList.length == 0) {
            return Collections.emptyMap();
        }
        Map<Object, CacheKey> result = new HashMap<>(pkList.length);
        for (Object primaryKey : pkList) {
            if (primaryKey == null) {
                continue;
            }
            CacheKey cached = getCacheKey(primaryKey, false);
            if (cached != null) {
                result.put(primaryKey, cached);
            }
        }
        return result;
    }

    @Override
    public void release() {
        targetIdentityMap.release();
    }

    @Override
    @SuppressWarnings("PMD.ProperCloneImplementation")
    public InfinispanCacheInterceptor clone() {
        return new InfinispanCacheInterceptor((IdentityMap) targetIdentityMap.clone(), interceptedSession);
    }
}
