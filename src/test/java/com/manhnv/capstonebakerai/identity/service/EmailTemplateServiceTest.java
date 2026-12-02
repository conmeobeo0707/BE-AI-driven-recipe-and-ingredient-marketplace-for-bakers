package com.manhnv.capstonebakerai.identity.service;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for EmailTemplateService.send (render HTML template + send multipart mail).
 * Uses the real templates under src/main/resources/templates/email.
 * UTCID numbers match sheet "EmailTemplateSend" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class EmailTemplateServiceTest {

    private static final String SENDER = "no-reply@bakerai.vn";
    private static final String RECIPIENT = "an@example.com";
    private static final String SUBJECT = "Mã xác minh email Baker AI";
    private static final String PLAIN_TEXT = "Mã xác minh email của bạn là 012345. Mã có hiệu lực trong 10 phút.";

    @Mock JavaMailSender mailSender;

    private EmailTemplateService emailTemplateService;

    @BeforeEach
    void setUp() {
        emailTemplateService = new EmailTemplateService(mailSender, SENDER);
    }

    private void givenMailSenderCreatesMessages() {
        when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
    }

    /** The message handed to the mail sender, with MIME headers finalized so part types can be read. */
    private MimeMessage sentMessage() throws Exception {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage message = captor.getValue();
        message.saveChanges();
        return message;
    }

    /** Returns the first body part with the given content type, searching nested multiparts. */
    private static String partText(Part part, String contentType) throws Exception {
        if (part.isMimeType(contentType)) {
            return (String) part.getContent();
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int index = 0; index < multipart.getCount(); index++) {
                BodyPart child = multipart.getBodyPart(index);
                String found = partText(child, contentType);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String html(MimeMessage message) throws Exception {
        return partText(message, "text/html");
    }

    // UTCID01
    @Test
    void send_verificationTemplate_shouldSendMultipartMailWithRenderedHtml() throws Exception {
        givenMailSenderCreatesMessages();

        emailTemplateService.send(RECIPIENT, SUBJECT, "email-verification.html", PLAIN_TEXT,
                Map.of("code", "012345", "expirationMinutes", "10"));

        MimeMessage message = sentMessage();
        assertThat(((InternetAddress) message.getFrom()[0]).getAddress()).isEqualTo(SENDER);
        assertThat(((InternetAddress) message.getAllRecipients()[0]).getAddress()).isEqualTo(RECIPIENT);
        assertThat(message.getSubject()).isEqualTo(SUBJECT);
        assertThat(partText(message, "text/plain")).isEqualTo(PLAIN_TEXT);
        assertThat(html(message))
                .contains("012345")
                .contains("10 phút")
                .doesNotContain("{{");
    }

    // UTCID02
    @Test
    void send_staffAccountTemplate_shouldReplaceAllPlaceholders() throws Exception {
        givenMailSenderCreatesMessages();

        emailTemplateService.send("staff@example.com", "Tài khoản Baker AI của bạn đã được tạo",
                "staff-account-created.html", "plain",
                Map.of("fullName", "Tran Thi Binh", "email", "staff@example.com",
                        "role", "BAKER_STAFF", "expirationMinutes", "10"));

        assertThat(html(sentMessage()))
                .contains("Tran Thi Binh")
                .contains("staff@example.com")
                .contains("BAKER_STAFF")
                .doesNotContain("{{");
    }

    // UTCID03
    @Test
    void send_valuesMissingForPlaceholders_shouldRenderEmptyStrings() throws Exception {
        givenMailSenderCreatesMessages();

        emailTemplateService.send(RECIPIENT, SUBJECT, "email-verification.html", PLAIN_TEXT, Map.of());

        assertThat(html(sentMessage()))
                .doesNotContain("{{")
                .doesNotContain("012345")
                .contains("<strong> phút</strong>");
    }

    // UTCID04
    @Test
    void send_extraValuesNotInTemplate_shouldBeIgnored() throws Exception {
        givenMailSenderCreatesMessages();

        emailTemplateService.send(RECIPIENT, SUBJECT, "email-verification.html", PLAIN_TEXT,
                Map.of("code", "012345", "expirationMinutes", "10", "unused", "SHOULD_NOT_APPEAR"));

        assertThat(html(sentMessage()))
                .contains("012345")
                .doesNotContain("SHOULD_NOT_APPEAR");
    }

    // UTCID05
    @Test
    void send_valueWithHtmlCharacters_shouldBeEscaped() throws Exception {
        givenMailSenderCreatesMessages();

        emailTemplateService.send("staff@example.com", "subject", "staff-account-created.html", "plain",
                Map.of("fullName", "<script>alert('x')</script> & \"Bob\"", "email", "staff@example.com",
                        "role", "STAFF", "expirationMinutes", "10"));

        assertThat(html(sentMessage()))
                .contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; &quot;Bob&quot;")
                .doesNotContain("<script>");
    }

    // UTCID06
    @Test
    void send_valueWithDollarAndBackslash_shouldBeInsertedLiterally() throws Exception {
        givenMailSenderCreatesMessages();

        emailTemplateService.send(RECIPIENT, SUBJECT, "email-verification.html", PLAIN_TEXT,
                Map.of("code", "$1\\2", "expirationMinutes", "10"));

        assertThat(html(sentMessage())).contains("$1\\2");
    }

    // UTCID07
    @Test
    void send_templateNotFound_shouldThrowMailPreparationException() {
        assertThatThrownBy(() -> emailTemplateService.send(RECIPIENT, SUBJECT, "missing.html", PLAIN_TEXT, Map.of()))
                .isInstanceOf(MailPreparationException.class)
                .hasMessage("Could not prepare email from template missing.html");
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    // UTCID08
    @Test
    void send_senderAddressEmpty_shouldThrowMailPreparationException() {
        givenMailSenderCreatesMessages();
        EmailTemplateService serviceWithoutSender = new EmailTemplateService(mailSender, "");

        assertThatThrownBy(() -> serviceWithoutSender.send(RECIPIENT, SUBJECT, "email-verification.html",
                PLAIN_TEXT, Map.of("code", "012345", "expirationMinutes", "10")))
                .isInstanceOf(MailPreparationException.class)
                .hasMessage("Could not prepare email from template email-verification.html");
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    // UTCID09
    @Test
    void send_invalidRecipientAddress_shouldThrowMailPreparationException() {
        givenMailSenderCreatesMessages();

        assertThatThrownBy(() -> emailTemplateService.send("an@@example.com", SUBJECT, "email-verification.html",
                PLAIN_TEXT, Map.of("code", "012345", "expirationMinutes", "10")))
                .isInstanceOf(MailPreparationException.class);
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    // UTCID10
    @Test
    void send_smtpFailure_shouldPropagateMailSendException() {
        givenMailSenderCreatesMessages();
        doThrow(new MailSendException("SMTP server unavailable")).when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> emailTemplateService.send(RECIPIENT, SUBJECT, "email-verification.html",
                PLAIN_TEXT, Map.of("code", "012345", "expirationMinutes", "10")))
                .isInstanceOf(MailSendException.class)
                .hasMessage("SMTP server unavailable");
    }
}
