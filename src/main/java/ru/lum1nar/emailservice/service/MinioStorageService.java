package ru.lum1nar.emailservice.service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import ru.lum1nar.emailservice.exception.ErrorCode;
import ru.lum1nar.emailservice.exception.IntegrationException;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/**
 * Сервис для работы с MinIO (S3-compatible).
 * Хранит вложения писем по ключу {@code emails/<UUID>_<имя_файла>}.
 * При старте приложения создаёт бакет, если он не существует.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MinioStorageService {

    private final S3Client s3Client;

    @Value("${cloud.s3.bucket}")
    private String bucketName;

    @PostConstruct
    public void init() {
        try {
            s3Client.headBucket(HeadBucketRequest.builder().bucket(bucketName).build());
            log.info("MinIO: бакет '{}' существует", bucketName);
        } catch (NoSuchBucketException e) {
            s3Client.createBucket(CreateBucketRequest.builder().bucket(bucketName).build());
            log.info("MinIO: бакет '{}' создан", bucketName);
        } catch (SdkException e) {
            log.error("MinIO: ошибка инициализации бакета '{}': {}", bucketName, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * Загружает файл в MinIO и возвращает его ключ.
     *
     * @param file загружаемый файл
     * @return ключ объекта в MinIO вида {@code emails/<UUID>_<filename>}
     * @throws IntegrationException если файл нечитаемый или MinIO недоступен
     */
    public String uploadFile(MultipartFile file) {
        String fileKey = "emails/" + UUID.randomUUID() + "_" + file.getOriginalFilename();
        try {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucketName)
                            .key(fileKey)
                            .contentType(file.getContentType())
                            .build(),
                    RequestBody.fromInputStream(file.getInputStream(), file.getSize()));

            log.debug("MinIO: файл '{}' загружен по ключу '{}'", file.getOriginalFilename(), fileKey);
            return fileKey;
        } catch (IOException e) {
            // FIX: заменяем RuntimeException на IntegrationException для структурированной обработки
            throw new IntegrationException(
                    ErrorCode.SMTP_ERROR,
                    Map.of("filename", String.valueOf(file.getOriginalFilename())),
                    e);
        } catch (SdkException e) {
            throw new IntegrationException(
                    ErrorCode.SMTP_ERROR,
                    Map.of("fileKey", fileKey),
                    e);
        }
    }

    /**
     * Скачивает файл из MinIO по ключу.
     *
     * @param fileKey ключ объекта в MinIO
     * @return содержимое файла как {@link ByteArrayResource}
     * @throws IntegrationException если MinIO недоступен или файл не найден
     */
    public ByteArrayResource downloadFileForEmail(String fileKey) {
        try {
            ResponseInputStream<GetObjectResponse> s3Object = s3Client.getObject(
                    GetObjectRequest.builder().bucket(bucketName).key(fileKey).build());
            byte[] bytes = s3Object.readAllBytes();
            log.debug("MinIO: файл '{}' скачан ({} байт)", fileKey, bytes.length);
            return new ByteArrayResource(bytes);
        } catch (IOException | SdkException e) {
            // FIX: заменяем RuntimeException на IntegrationException
            throw new IntegrationException(
                    ErrorCode.SMTP_ERROR,
                    Map.of("fileKey", fileKey),
                    e);
        }
    }
}