package ru.ifmo.se.persistence.s3;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import ru.ifmo.se.application.exception.SnapshotCommitException;
import ru.ifmo.se.application.exception.SnapshotEtagMismatchException;
import ru.ifmo.se.application.exception.SnapshotNotFoundException;
import ru.ifmo.se.application.exception.SnapshotSizeMismatchException;
import ru.ifmo.se.application.exception.SnapshotVerifyException;
import ru.ifmo.se.application.exception.StorageException;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javax.transaction.xa.Xid;

@ApplicationScoped
class S3PreparedStorage {
    private static final String PREPARED_PREFIX = "prepared/";
    private static final String META_FINAL_KEY = "final-key";

    @Inject
    private S3ObjectClient objectClient;

    String stage(Xid xid, PreparedUpload upload) {
        String preparedKey = buildTransactionPrefix(xid) + upload.fileName();
        try {
            Optional<String> expectedEtag = objectClient.put(
                    preparedKey,
                    upload.content(),
                    upload.contentType(),
                    Map.of(META_FINAL_KEY, upload.finalKey())
            );
            verify(preparedKey, (long) upload.content().length, expectedEtag);
            return preparedKey;
        } catch (StorageException e) {
            deleteQuietly(preparedKey);
            throw e;
        }
    }

    boolean promote(Xid xid, String knownPreparedKey, PreparedUpload upload) {
        String preparedKey = knownPreparedKey != null
                ? knownPreparedKey
                : objectClient.listKeys(buildTransactionPrefix(xid)).stream().findFirst().orElse(null);
        if (preparedKey == null) {
            return upload != null && objectClient.head(upload.finalKey()).isPresent();
        }

        Optional<TargetObject> targetOpt = resolveTarget(preparedKey, upload);
        if (targetOpt.isEmpty()) {
            return false;
        }

        TargetObject target = targetOpt.get();
        try {
            Optional<String> copiedEtag = objectClient.copy(preparedKey, target.key(), target.contentType());
            verify(target.key(), target.expectedLength(), copiedEtag);
            objectClient.delete(preparedKey);
        } catch (SnapshotNotFoundException e) {
            verify(target.key(), target.expectedLength(), Optional.empty());
        }
        return true;
    }

    void abort(Xid xid, String knownPreparedKey) {
        if (knownPreparedKey != null) {
            objectClient.delete(knownPreparedKey);
        } else {
            for (String key : objectClient.listKeys(buildTransactionPrefix(xid))) {
                objectClient.delete(key);
            }
        }
    }

    Xid[] listPreparedXids() {
        return objectClient.listKeys(PREPARED_PREFIX).stream()
                .map(S3PreparedStorage::extractEncodedXid)
                .flatMap(Optional::stream)
                .distinct()
                .map(XidCodec::decode)
                .flatMap(Optional::stream)
                .toArray(Xid[]::new);
    }

    private Optional<TargetObject> resolveTarget(String preparedKey, PreparedUpload upload) {
        if (upload != null) {
            return Optional.of(new TargetObject(
                    upload.finalKey(),
                    upload.contentType(),
                    (long) upload.content().length
            ));
        }
        return objectClient.head(preparedKey).map(metadata -> {
            String targetKey = metadata.userMetadata().get(META_FINAL_KEY);
            if (targetKey == null || targetKey.isBlank()) {
                throw new SnapshotCommitException(
                        new IllegalStateException("Missing final-key metadata on prepared object: " + preparedKey));
            }
            return new TargetObject(
                    targetKey,
                    S3SnapshotNaming.resolveContentType(metadata.contentType()),
                    metadata.contentLength()
            );
        });
    }

    private void verify(String key, Long expectedLength, Optional<String> expectedEtag) {
        S3ObjectClient.ObjectMetadata metadata = objectClient.head(key)
                .orElseThrow(() -> new SnapshotVerifyException(new SnapshotNotFoundException(key)));
        if (expectedLength != null && !Objects.equals(metadata.contentLength(), expectedLength)) {
            throw new SnapshotSizeMismatchException();
        }
        if (expectedEtag.isPresent() && !Objects.equals(expectedEtag.get(), metadata.eTag())) {
            throw new SnapshotEtagMismatchException();
        }
    }

    @SuppressWarnings("PMD.EmptyCatchBlock")
    private void deleteQuietly(String key) {
        try {
            objectClient.delete(key);
        } catch (StorageException ignore) {
        }
    }

    private static String buildTransactionPrefix(Xid xid) {
        return PREPARED_PREFIX + XidCodec.encode(xid) + "/";
    }

    private static Optional<String> extractEncodedXid(String objectKey) {
        if (objectKey == null || !objectKey.startsWith(PREPARED_PREFIX)) {
            return Optional.empty();
        }
        int end = objectKey.indexOf('/', PREPARED_PREFIX.length());
        return end > PREPARED_PREFIX.length()
                ? Optional.of(objectKey.substring(PREPARED_PREFIX.length(), end))
                : Optional.empty();
    }

    record PreparedUpload(String fileName, String finalKey, byte[] content, String contentType) {
        PreparedUpload {
            content = content.clone();
        }
    }

    private record TargetObject(String key, String contentType, Long expectedLength) {
    }
}
