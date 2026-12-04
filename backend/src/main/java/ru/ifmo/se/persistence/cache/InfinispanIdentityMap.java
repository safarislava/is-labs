package ru.ifmo.se.persistence.cache;

import org.eclipse.persistence.descriptors.ClassDescriptor;
import org.eclipse.persistence.internal.identitymaps.CacheKey;
import org.eclipse.persistence.internal.identitymaps.FullIdentityMap;
import org.eclipse.persistence.internal.identitymaps.IdentityMapKeyEnumeration;
import org.eclipse.persistence.internal.sessions.AbstractSession;
import org.infinispan.Cache;
import org.infinispan.manager.DefaultCacheManager;

import java.io.Serial;
import java.util.ArrayList;
import java.util.Enumeration;

@SuppressWarnings("PMD.CloseResource")
public final class InfinispanIdentityMap extends FullIdentityMap {
    @Serial
    private static final long serialVersionUID = 1L;

    public InfinispanIdentityMap(
            int size,
            ClassDescriptor descriptor,
            AbstractSession session,
            boolean isIsolated) {
        super();
        this.maxSize = size;
        this.descriptor = descriptor;
        this.session = session;
        this.isIsolated = isIsolated;
        DefaultCacheManager manager = (DefaultCacheManager) session.getRootSession(null)
                .getProperty(DefaultCacheManager.class.getName());
        this.cacheKeys = manager.getCache(descriptor.getJavaClass().getName());
    }

    @Override
    public CacheKey createCacheKey(
            Object primaryKey,
            Object object,
            Object writeLockValue,
            long readTime) {
        return new InfinispanCacheKey(primaryKey, object, writeLockValue, readTime, isIsolated);
    }

    @Override
    public CacheKey getCacheKey(Object primaryKey, boolean forMerge) {
        return primaryKey != null ? super.getCacheKey(primaryKey, forMerge) : null;
    }

    @Override
    public CacheKey put(Object key, Object value, Object writeLockValue, long readTime) {
        return key != null ? super.put(key, value, writeLockValue, readTime) : null;
    }

    @Override
    public Enumeration<CacheKey> keys(boolean checkReadLocks) {
        return new IdentityMapKeyEnumeration(new ArrayList<>(cacheKeys.values()), checkReadLocks);
    }

    @Override
    public void release() {
        cacheKeys.clear();
    }

    @Override
    @SuppressWarnings("PMD.ProperCloneImplementation")
    public InfinispanIdentityMap clone() {
        return new InfinispanIdentityMap(maxSize, descriptor, session, isIsolated);
    }

    private Cache<Object, CacheKey> infinispanCache() {
        return (Cache<Object, CacheKey>) cacheKeys;
    }

    private static final class InfinispanCacheKey extends CacheKey {
        @Serial
        private static final long serialVersionUID = 1L;

        private InfinispanCacheKey(
                Object primaryKey,
                Object object,
                Object writeLockValue,
                long readTime,
                boolean isIsolated) {
            super(primaryKey, object, writeLockValue, readTime, isIsolated);
        }

        @Override
        public void setObject(Object object) {
            super.setObject(object);
            if (getOwningMap() instanceof InfinispanIdentityMap owningMap) {
                Object primaryKey = getKey();
                if (primaryKey != null && object != null) {
                    owningMap.infinispanCache().replace(primaryKey, this);
                }
            }
        }

        @Override
        public void setInvalidationState(int invalidationState) {
            super.setInvalidationState(invalidationState);
            if (invalidationState == CACHE_KEY_INVALID
                    && getOwningMap() instanceof InfinispanIdentityMap owningMap) {
                Object primaryKey = getKey();
                if (primaryKey != null) {
                    owningMap.infinispanCache().remove(primaryKey);
                }
            }
        }
    }
}
