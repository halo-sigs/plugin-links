<script lang="ts" setup>
import { linkAiApiClient } from "@/api";
import type { LinkCommentExtractionResult, LinkCommentSummaryDTO } from "@/api/generated";
import { commentPlainText } from "@/utils/comment-content";
import { IconClose, Toast, VButton, VCard, VEmpty, VLoading } from "@halo-dev/components";
import { utils } from "@halo-dev/ui-shared";
import { computed, ref, shallowRef } from "vue";
import MdiCommentTextOutline from "~icons/mdi/comment-text-outline";
import MdiRobot from "~icons/mdi/robot";

const emit = defineEmits<{
  (event: "extract", result: LinkCommentExtractionResult): void;
}>();

const showPanel = shallowRef(false);
const isLoadingComments = shallowRef(false);
const isExtracting = shallowRef(false);
const recentComments = ref<LinkCommentSummaryDTO[]>([]);
const selectedCommentName = shallowRef<string | undefined>(undefined);
const manualCommentText = shallowRef("");

const displayComments = computed(() =>
  recentComments.value.map((comment) => ({
    ...comment,
    plainContent: commentPlainText(comment),
  })),
);

async function handleFetchComments() {
  if (isLoadingComments.value) return;
  isLoadingComments.value = true;
  try {
    const { data } = await linkAiApiClient.ai.listRecentLinkComments();
    recentComments.value = data;
    if (!data.length) {
      Toast.info("暂无评论");
    }
  } catch {
    // Halo's API interceptor shows request failure toasts.
  } finally {
    isLoadingComments.value = false;
  }
}

function selectComment(comment: LinkCommentSummaryDTO) {
  selectedCommentName.value = comment.name;
  manualCommentText.value = commentPlainText(comment);
}

async function handleAiExtract() {
  const content = manualCommentText.value.trim();
  if (!content) {
    Toast.error("请选择一条评论或输入评论内容");
    return;
  }
  if (isExtracting.value) return;
  isExtracting.value = true;
  try {
    const { data: result } = await linkAiApiClient.ai.extractLinkFromComment({
      linkCommentExtractionRequest: { content },
    });
    emit("extract", result);
    Toast.success("AI 识别成功");
    showPanel.value = false;
    reset();
  } finally {
    isExtracting.value = false;
  }
}

function reset() {
  selectedCommentName.value = undefined;
  manualCommentText.value = "";
  recentComments.value = [];
}

function open() {
  showPanel.value = true;
  handleFetchComments();
}
</script>

<template>
  <div>
    <div v-if="!showPanel" class=":uno: flex gap-2 items-center">
      <VButton size="sm" @click="open">
        <template #icon>
          <MdiRobot class=":uno: size-4" />
        </template>
        从评论识别
      </VButton>
      <span class=":uno: text-xs text-foreground-muted">通过 AI 从访客评论中提取友链信息</span>
    </div>
    <VCard v-else variant="soft">
      <div class=":uno: space-y-4">
        <div class=":uno: flex items-center justify-between">
          <div class=":uno: flex gap-2 items-center">
            <MdiRobot class=":uno: text-primary size-5" />
            <span class=":uno: text-sm text-foreground font-semibold">从评论识别友链</span>
          </div>
          <VButton size="xs" variant="ghost" shape="circle" label="关闭" @click="showPanel = false">
            <template #icon>
              <IconClose />
            </template>
          </VButton>
        </div>

        <p class=":uno: text-xs text-foreground-muted">从最新评论中提取网站地址、名称、Logo、描述和 RSS 订阅地址。</p>

        <VButton size="sm" :loading="isLoadingComments" @click="handleFetchComments">
          <template #icon>
            <MdiCommentTextOutline class=":uno: size-4" />
          </template>
          获取最新评论
        </VButton>

        <div v-if="isLoadingComments" class=":uno: py-6 flex justify-center">
          <VLoading class=":uno: text-foreground-subtle size-5" />
        </div>

        <VCard v-else-if="recentComments.length" flush shadow="never">
          <div class=":uno: max-h-52 overflow-y-auto divide-border divide-y">
            <div
              v-for="comment in displayComments"
              :key="comment.name"
              class=":uno: px-3 py-2.5 cursor-pointer transition-colors"
              :class="
                selectedCommentName === comment.name ? ':uno: bg-primary-soft' : ':uno: hover:bg-surface-hover-subtle'
              "
              @click="selectComment(comment)"
            >
              <div class=":uno: flex gap-2 items-center justify-between">
                <div class=":uno: flex gap-2 min-w-0 items-center">
                  <span
                    class=":uno: rounded-full flex-none size-2 inline-block"
                    :class="selectedCommentName === comment.name ? ':uno: bg-primary' : ':uno: bg-border-strong'"
                  ></span>
                  <span class=":uno: text-sm text-foreground font-medium truncate">
                    {{ comment.ownerName || "匿名" }}
                  </span>
                </div>
                <span class=":uno: text-xs text-foreground-subtle flex-none">
                  {{ utils.date.timeAgo(comment.creationTime) }}
                </span>
              </div>
              <p class=":uno: text-xs text-foreground-muted mt-1 pl-4 line-clamp-2">
                {{ comment.plainContent }}
              </p>
            </div>
          </div>
        </VCard>

        <VEmpty v-else size="sm" :show-image="false" title="暂无评论" message="可手动在下方粘贴评论内容" />

        <FormKit
          v-model="manualCommentText"
          type="textarea"
          name="commentContent"
          label="评论内容"
          help="可手动粘贴或编辑"
          rows="3"
          auto-height
          placeholder="选择上方评论或手动粘贴内容，AI 将从中提取友链信息..."
        ></FormKit>

        <div class=":uno: flex justify-end">
          <VButton size="sm" color="primary" :loading="isExtracting" @click="handleAiExtract">
            <template #icon>
              <MdiRobot class=":uno: size-4" />
            </template>
            AI 识别
          </VButton>
        </div>
      </div>
    </VCard>
  </div>
</template>
