package ru.ifmo.se.persistence.s3;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import ru.ifmo.se.application.exception.SnapshotCommitException;
import ru.ifmo.se.application.exception.SnapshotDownloadException;
import ru.ifmo.se.application.exception.SnapshotListException;
import ru.ifmo.se.application.exception.SnapshotNotFoundException;
import ru.ifmo.se.application.exception.SnapshotUploadException;
import ru.ifmo.se.application.exception.SnapshotVerifyException;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.model.CopyObjectResult;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.MetadataDirective;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
class S3ObjectClient {
    private static final int HTTP_NOT_FOUND = 404;

    @Inject
    private S3DataSource s3DataSource;

    ObjectPayload get(String key) {
        try {
            ResponseBytes<GetObjectResponse> response = s3DataSource.getS3Client()
                    .getObjectAsBytes(b -> b.bucket(s3DataSource.getBucket()).key(key));
            return new ObjectPayload(
                    response.asByteArray(),
                    S3SnapshotNaming.resolveContentType(response.response().contentType())
            );
        } catch (NoSuchKeyException e) {
            throw new SnapshotNotFoundException(key, e);
        } catch (SdkException | UncheckedIOException e) {
            throw new SnapshotDownloadException(e);
        }
    }

    Optional<String> put(String key, byte[] content, String contentType, Map<String, String> metadata) {
        String bucket = s3DataSource.getBucket();
        try {
            return Optional.ofNullable(s3DataSource.getS3Client().putObject(
                    b -> b.bucket(bucket)
                            .key(key)
                            .contentType(contentType)
                            .contentLength((long) content.length)
                            .metadata(metadata),
                    RequestBody.fromBytes(content)).eTag());
        } catch (SdkException | UncheckedIOException e) {
            throw new SnapshotUploadException(e);
        }
    }

    Optional<String> copy(String sourceKey, String targetKey, String contentType) {
        String bucket = s3DataSource.getBucket();
        try {
            return Optional.ofNullable(s3DataSource.getS3Client()
                            .copyObject(b -> b.sourceBucket(bucket)
                                    .sourceKey(sourceKey)
                                    .destinationBucket(bucket)
                                    .destinationKey(targetKey)
                                    .contentType(contentType)
                                    .metadata(Map.of())
                                    .metadataDirective(MetadataDirective.REPLACE))
                            .copyObjectResult())
                    .map(CopyObjectResult::eTag);
        } catch (NoSuchKeyException e) {
            throw new SnapshotNotFoundException(sourceKey, e);
        } catch (SdkException | UncheckedIOException e) {
            throw new SnapshotCommitException(e);
        }
    }

    Optional<ObjectMetadata> head(String key) {
        String bucket = s3DataSource.getBucket();
        try {
            HeadObjectResponse response = s3DataSource.getS3Client()
                    .headObject(b -> b.bucket(bucket).key(key));
            return Optional.of(new ObjectMetadata(
                    response.contentType(),
                    response.contentLength(),
                    response.eTag(),
                    response.metadata()
            ));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == HTTP_NOT_FOUND) {
                return Optional.empty();
            }
            throw new SnapshotVerifyException(e);
        } catch (SdkException | UncheckedIOException e) {
            throw new SnapshotVerifyException(e);
        }
    }

    @SuppressWarnings("PMD.EmptyCatchBlock")
    void delete(String key) {
        try {
            s3DataSource.getS3Client().deleteObject(b -> b.bucket(s3DataSource.getBucket()).key(key));
        } catch (NoSuchKeyException ignore) {
        } catch (SdkException | UncheckedIOException e) {
            throw new SnapshotCommitException(e);
        }
    }

    List<String> listKeys(String prefix) {
        try {
            return s3DataSource.getS3Client()
                    .listObjectsV2Paginator(b -> b.bucket(s3DataSource.getBucket()).prefix(prefix))
                    .contents()
                    .stream()
                    .map(S3Object::key)
                    .toList();
        } catch (SdkException | UncheckedIOException e) {
            throw new SnapshotListException(e);
        }
    }

    record ObjectPayload(byte[] content, String contentType) {
    }

    record ObjectMetadata(String contentType, Long contentLength, String eTag, Map<String, String> userMetadata) {
    }
}
