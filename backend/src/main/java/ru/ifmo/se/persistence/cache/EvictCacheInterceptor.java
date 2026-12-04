package ru.ifmo.se.persistence.cache;

import jakarta.annotation.Priority;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;
import jakarta.persistence.Cache;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.io.Serial;
import java.io.Serializable;

@Interceptor
@EvictCache
@Priority(Interceptor.Priority.APPLICATION)
public class EvictCacheInterceptor implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @PersistenceContext
    private transient EntityManager entityManager;

    @AroundInvoke
    @SuppressWarnings("PMD.SignatureDeclareThrowsException")
    public Object evict(InvocationContext context) throws Exception {
        Object result = context.proceed();

        EvictCache annotation = context.getMethod().getAnnotation(EvictCache.class);
        Class<?>[] entityClasses = annotation != null ? annotation.value() : new Class<?>[0];

        Cache jpaCache = entityManager.getEntityManagerFactory().getCache();
        if (entityClasses.length == 0) {
            jpaCache.evictAll();
        } else {
            for (Class<?> entityClass : entityClasses) {
                jpaCache.evict(entityClass);
            }
        }

        entityManager.clear();
        return result;
    }
}
