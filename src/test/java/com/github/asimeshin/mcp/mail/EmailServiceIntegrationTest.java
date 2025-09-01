package com.github.asimeshin.mcp.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.asimeshin.mcp.mail.MailMcpApplication.EmailService.EmailMessage;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.Message;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(
        properties = {
            "spring.mail.host=localhost",
            "spring.mail.port=3025",
            "spring.mail.username=sender@test.com",
            "spring.mail.password=test",
            "spring.mail.properties.mail.smtp.starttls.enable=false",
            "spring.mail.properties.mail.smtp.starttls.required=false"
        })
class EmailServiceIntegrationTest {

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP)
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("sender@test.com", "test"));

    @Autowired
    private MailMcpApplication.EmailService emailService;

    @AfterEach
    public void reset() {
        greenMail.reset();
    }

    public static Stream<Arguments> emails() {
        return Stream.of(
                Arguments.of(EmailMessage.builder()
                        .to(List.of("recipient@test.com"))
                        .subject("Test Subject")
                        .text("Test email body")
                        .cc(List.of("cc@test.com"))
                        .build()),
                Arguments.of(EmailMessage.builder()
                        .to(List.of("recipient@test.com"))
                        .subject("Test Subject")
                        .text("Test email body")
                        .build()));
    }

    @ParameterizedTest
    @MethodSource("emails")
    void testSendEmail(final EmailMessage emailMessage) throws Exception {
        emailService.sendEmail(emailMessage);

        assertTrue(greenMail.waitForIncomingEmail(5000, emailMessage.getTotalRecipients()));

        final Message messageTo = greenMail.getReceivedMessages()[0];
        assertEquals("Test Subject", messageTo.getSubject());
        assertEquals("sender@test.com", messageTo.getFrom()[0].toString());
        assertEquals("recipient@test.com", messageTo.getAllRecipients()[0].toString());
        assertEquals("Test email body", messageTo.getContent().toString());

        if (emailMessage.cc() == null) return;
        assertEquals("cc@test.com", messageTo.getRecipients(Message.RecipientType.CC)[0].toString());

        final Message messageCc = greenMail.getReceivedMessages()[1];
        assertEquals("Test Subject", messageCc.getSubject());
        assertEquals("sender@test.com", messageCc.getFrom()[0].toString());
        assertEquals("recipient@test.com", messageCc.getAllRecipients()[0].toString());
        assertEquals("Test email body", messageCc.getContent().toString());
        assertEquals("cc@test.com", messageCc.getRecipients(Message.RecipientType.CC)[0].toString());
    }
}
