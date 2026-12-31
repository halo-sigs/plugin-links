package run.halo.links.endpoint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.app.plugin.ReactiveSettingFetcher;
import run.halo.links.dto.LinkCommentNotificationSettings;

@ExtendWith(MockitoExtension.class)
class LinkCommentNotificationSettingsFetcherTest {

    @Mock
    ReactiveSettingFetcher settingFetcher;

    @Test
    void shouldFailClosedWhenSettingsAreMissingOrUnreadable() {
        when(settingFetcher.fetch(LinkCommentNotificationSettingsFetcher.SETTING_GROUP,
            LinkCommentNotificationSettings.class))
            .thenReturn(Mono.empty(), Mono.error(new IllegalStateException("unavailable")));
        var fetcher = new LinkCommentNotificationSettingsFetcher(settingFetcher);

        StepVerifier.create(fetcher.fetch())
            .assertNext(settings -> {
                assertThat(settings.notificationEnabled()).isFalse();
                assertThat(settings.notificationRecipients()).isEmpty();
            })
            .verifyComplete();
        StepVerifier.create(fetcher.fetch())
            .assertNext(settings -> {
                assertThat(settings.notificationEnabled()).isFalse();
                assertThat(settings.notificationRecipients()).isEmpty();
            })
            .verifyComplete();
    }

    @Test
    void shouldExposeUnreadableSettingsToStrictCaller() {
        when(settingFetcher.fetch(LinkCommentNotificationSettingsFetcher.SETTING_GROUP,
            LinkCommentNotificationSettings.class))
            .thenReturn(Mono.error(new IllegalStateException("settings unavailable")));
        var fetcher = new LinkCommentNotificationSettingsFetcher(settingFetcher);

        StepVerifier.create(fetcher.fetchStrict())
            .expectErrorMatches(error -> error instanceof IllegalStateException
                && "settings unavailable".equals(error.getMessage()))
            .verify();
    }

    @Test
    void shouldNormalizeRecipientsAndRequireBothEnableFlagAndRecipient() {
        var raw = new LinkCommentNotificationSettings();
        raw.setEnabled(true);
        raw.setRecipients(Arrays.asList(" admin ", null, "", "admin", " reviewer "));
        when(settingFetcher.fetch(LinkCommentNotificationSettingsFetcher.SETTING_GROUP,
            LinkCommentNotificationSettings.class)).thenReturn(Mono.just(raw));

        StepVerifier.create(new LinkCommentNotificationSettingsFetcher(settingFetcher).fetch())
            .assertNext(settings -> {
                assertThat(settings.notificationEnabled()).isTrue();
                assertThat(settings.notificationRecipients())
                    .containsExactly("admin", "reviewer");
            })
            .verifyComplete();

        raw.setRecipients(List.of());
        var withoutRecipients = raw.normalized();
        assertThat(withoutRecipients.notificationEnabled()).isFalse();
        assertThat(withoutRecipients.notificationRecipients()).isEmpty();

        raw.setRecipients(List.of("admin"));
        raw.setEnabled(false);
        var disabled = raw.normalized();
        assertThat(disabled.notificationEnabled()).isFalse();
        assertThat(disabled.notificationRecipients()).containsExactly("admin");
    }
}
