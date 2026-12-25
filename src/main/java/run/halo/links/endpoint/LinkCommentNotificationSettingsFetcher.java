package run.halo.links.endpoint;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.ReactiveSettingFetcher;
import run.halo.links.dto.LinkCommentNotificationSettings;

@Slf4j
@Component
@RequiredArgsConstructor
public class LinkCommentNotificationSettingsFetcher {

    public static final String SETTING_GROUP = "comment";

    private final ReactiveSettingFetcher settingFetcher;

    public Mono<LinkCommentNotificationSettings> fetch() {
        return fetchStrict()
            .onErrorResume(error -> {
                log.warn("[plugin-links] Failed to load comment notification settings, "
                    + "disabling comment notifications", error);
                return Mono.just(LinkCommentNotificationSettings.defaults().normalized());
            });
    }

    public Mono<LinkCommentNotificationSettings> fetchStrict() {
        return settingFetcher.fetch(SETTING_GROUP, LinkCommentNotificationSettings.class)
            .defaultIfEmpty(LinkCommentNotificationSettings.defaults())
            .map(LinkCommentNotificationSettings::normalized);
    }
}
