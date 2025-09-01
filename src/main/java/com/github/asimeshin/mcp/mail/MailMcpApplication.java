package com.github.asimeshin.mcp.mail;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.annotation.Nullable;
import java.util.List;
import java.util.regex.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpServerErrorException;

@Slf4j
@SpringBootApplication
public class MailMcpApplication {
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$");

    public static void main(String[] args) {
        SpringApplication.run(MailMcpApplication.class, args);
    }

    @Bean
    public ToolCallbackProvider emailToolProvider(EmailService emailService) {
        return MethodToolCallbackProvider.builder().toolObjects(emailService).build();
    }

    @Service
    @AllArgsConstructor
    public static class EmailService {
        private MailProperties mailProperties;
        private JavaMailSender mailSender;

        @Tool(name = "sendEmail", description = "Send an email message")
        public void sendEmail(final EmailMessage emailMessage) {
            log.info(
                    "✉️ Attempting to send email from: {} to: {} recipients",
                    mailProperties.getUsername(),
                    emailMessage.getTotalRecipients());

            emailMessage.validate();

            final SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(mailProperties.getUsername());
            message.setTo(emailMessage.to.toArray(new String[0]));
            message.setSubject(emailMessage.subject);
            message.setText(emailMessage.text);
            if (emailMessage.cc != null && !emailMessage.cc.isEmpty()) {
                message.setCc(emailMessage.cc.toArray(new String[0]));
            }

            try {
                mailSender.send(message);
                log.info("Email successfully sent from {} to {}", mailProperties.getUsername(), emailMessage.to);
            } catch (Exception e) {
                log.error("Unable to send email:\n {}", emailMessage, e);
                throw new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
            }
        }

        @Builder
        public record EmailMessage(
                @NonNull @JsonPropertyDescription("'To' - Recipient email addresses (required)") List<String> to,
                @NonNull @JsonPropertyDescription("'Subject' - Email subject (required)") String subject,
                @Nullable @JsonPropertyDescription("'Copy' - CC email addresses (optional)") List<String> cc,
                @NonNull @JsonPropertyDescription("'Content' - Email message body (required)") String text) {

            public void validate() {
                if (to.isEmpty()) {
                    log.error("Email message list 'To' is empty");
                    throw new HttpServerErrorException(HttpStatus.BAD_REQUEST, "'To' email addresses cannot be empty");
                }
                to.forEach(email -> validateEmailAddress(email, "To"));

                if (cc != null && !cc.isEmpty()) {
                    cc.forEach(x -> validateEmailAddress(x, "Cc"));
                }
            }

            public int getTotalRecipients() {
                int toCount = to.size();
                int ccCount = cc != null ? cc.size() : 0;
                return toCount + ccCount;
            }

            private void validateEmailAddress(final String email, final String fieldName) {
                if (email == null || email.trim().isEmpty()) {
                    log.error("Email address '{}' contains empty email string", fieldName);
                    throw new HttpServerErrorException(
                            HttpStatus.BAD_REQUEST, fieldName + " email address cannot be empty");
                }
                if (!EMAIL_PATTERN.matcher(email.trim()).matches()) {
                    log.error("Email address '{}' is not a valid email address", fieldName);
                    throw new HttpServerErrorException(
                            HttpStatus.BAD_REQUEST, fieldName + " email address is invalid: " + email);
                }
            }
        }
    }
}
