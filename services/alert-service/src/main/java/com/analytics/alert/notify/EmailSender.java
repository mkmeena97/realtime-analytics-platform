package com.analytics.alert.notify;

import com.analytics.alert.history.AlertEvent;
import com.analytics.alert.history.AlertEventRepository;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.time.Instant;
import java.util.List;

/**
 * Sends alert emails. Emails are queued with the alert itself and sent here, so a mail server outage
 * never loses one: failed sends are retried with growing waits, then marked as failed.
 */
@Component
public class EmailSender {

    private static final Logger log = LoggerFactory.getLogger(EmailSender.class);
    private static final int BATCH = 20;

    private final AlertEventRepository events;
    private final JavaMailSender mail;
    private final String from;
    private final String publicUrl;

    public EmailSender(AlertEventRepository events, JavaMailSender mail,
                       @Value("${app.alerts.mail-from}") String from, @Value("${app.alerts.public-url}") String publicUrl) {
        this.events = events;
        this.mail = mail;
        this.from = from;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @Scheduled(fixedDelayString = "${app.alerts.email-interval-ms:5000}")
    @Transactional
    public void sendDue() {
        Instant now = Instant.now();
        List<AlertEvent> due = events.lockDueEmails(now, BATCH);
        for (AlertEvent event : due) {
            try {
                mail.send(message(event));
                event.emailSent();
            } catch (MailException | jakarta.mail.MessagingException e) {
                log.warn("Could not send the email for alert {}: {}", event.getId(), e.getMessage());
                event.emailFailed("The email could not be sent: " + e.getMessage(), now);
            }
        }
    }

    private MimeMessage message(AlertEvent event) throws jakarta.mail.MessagingException {
        MimeMessage message = mail.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(from);
        helper.setTo(event.getEmailTo());
        helper.setSubject("Alert: " + event.getRuleName());
        String link = publicUrl + "/alerts";
        helper.setText(
                event.getMessage() + "\n\nSee your alerts: " + link + "\n",
                """
                <div style="font-family:Segoe UI,Arial,sans-serif;font-size:15px;color:#172231;max-width:560px">
                  <p style="font-size:17px;font-weight:600;margin:0 0 8px">%s</p>
                  <p style="margin:0 0 16px">%s</p>
                  <p style="margin:0"><a href="%s" style="color:#0E6B73">See your alerts</a></p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(event.getRuleName()), HtmlUtils.htmlEscape(event.getMessage()),
                        HtmlUtils.htmlEscape(link)));
        return message;
    }
}
