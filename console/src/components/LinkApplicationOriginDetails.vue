<script lang="ts" setup>
import type { LinkApplication } from "@/api/generated";
import { useLinkApplicationOriginComment } from "@/composables/use-link-application";
import { htmlToPlainText } from "@/utils/comment-content";
import { linkApplicationCommentRoute, linkApplicationSubjectMeta } from "@/utils/link-application-origin";
import { linkApplicationOriginCommentErrorState } from "@/utils/link-application-review";
import { IconExternalLinkLine, VCard } from "@halo-dev/components";
import { utils } from "@halo-dev/ui-shared";
import { computed } from "vue";

const props = defineProps<{
  application: LinkApplication;
}>();

const origin = computed(() => props.application.spec.origin);

const { data: originComment, isLoading, error } = useLinkApplicationOriginComment(computed(() => props.application));

const errorState = computed(() => (error.value ? linkApplicationOriginCommentErrorState(error.value) : undefined));

const subject = computed(() => linkApplicationSubjectMeta(originComment.value?.subject));
const commentRoute = computed(() => linkApplicationCommentRoute(props.application));
const commentContent = computed(() => htmlToPlainText(originComment.value?.raw || ""));
</script>

<template>
  <VCard v-if="origin.type === 'COMMENT'" variant="soft" title="评论识别信息">
    <div class=":uno: space-y-3">
      <p v-if="isLoading" class=":uno: text-sm text-foreground-muted">正在加载评论...</p>
      <p v-else-if="errorState === 'forbidden'" class=":uno: text-sm text-foreground-muted">
        当前账号没有查看来源评论的权限
      </p>
      <p v-else-if="errorState === 'error'" class=":uno: text-sm text-foreground-muted">
        来源评论加载失败，请稍后重试
      </p>
      <p v-else-if="!originComment" class=":uno: text-sm text-foreground-muted">原评论不可用（可能已被删除）</p>

      <template v-else>
        <blockquote
          v-if="commentContent"
          class=":uno: text-sm text-foreground-secondary leading-6 pl-3 border-l-2 border-border-strong max-h-60 whitespace-pre-wrap break-words overflow-auto"
        >
          {{ commentContent }}
        </blockquote>

        <div class=":uno: text-xs text-foreground-muted flex flex-wrap gap-x-4 gap-y-1.5 items-center">
          <a
            v-if="subject?.url"
            :href="subject.url"
            target="_blank"
            rel="noopener noreferrer"
            class=":uno: text-primary-strong inline-flex gap-1 items-center hover:underline"
          >
            {{ subject.label }}
            <IconExternalLinkLine class=":uno: shrink-0 h-3 w-3" />
          </a>
          <span v-else>来源页面不可用</span>
          <span v-if="originComment.creationTime">评论于 {{ utils.date.format(originComment.creationTime) }}</span>
          <RouterLink v-if="commentRoute" :to="commentRoute" class=":uno: text-primary-strong hover:underline">
            打开评论管理
          </RouterLink>
        </div>
      </template>
    </div>
  </VCard>
</template>
