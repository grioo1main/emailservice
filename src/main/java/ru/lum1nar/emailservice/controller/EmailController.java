package ru.lum1nar.emailservice.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import ru.lum1nar.emailservice.dto.EmailDtoResponse;
import ru.lum1nar.emailservice.dto.EmailRequest;
import ru.lum1nar.emailservice.dto.EmailSendResponse;
import ru.lum1nar.emailservice.entity.Email;
import ru.lum1nar.emailservice.entity.EmailStatus;
import ru.lum1nar.emailservice.mapper.EmailMapper;
import ru.lum1nar.emailservice.service.EmailService;

import java.util.List;

@RestController
@RequestMapping("/api/emails")
@RequiredArgsConstructor
public class EmailController {

    private final EmailService emailService;
    private final EmailMapper emailMapper;

    @PostMapping(value = "/send", consumes = "multipart/form-data")
    public ResponseEntity<EmailSendResponse> sendEmail(
            @Valid @ModelAttribute EmailRequest request,
            @RequestParam(value = "file", required = false) List<MultipartFile> files) {

        List<MultipartFile> attachments = (files == null || files.isEmpty()) ? null : files;
        Email email = emailService.createEmailAndSaveFile(request, attachments);
        return ResponseEntity.accepted()
                .body(new EmailSendResponse(email.getId(), email.getStatus()));
    }

    @GetMapping("/dlt")
    public ResponseEntity<List<EmailDtoResponse>> getDltEmails() {
        List<EmailDtoResponse> result = emailService.getDltEmails()
                .stream()
                .map(emailMapper::toDto)
                .toList();
        return ResponseEntity.ok(result);
    }

    @PostMapping("/retry/{id}")
    public ResponseEntity<EmailSendResponse> retryEmail(@PathVariable Long id) {
        emailService.manualRetry(id);
        return ResponseEntity.accepted()
                .body(new EmailSendResponse(id, EmailStatus.PENDING));
    }
}
