<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { t } from '@/i18n'

const props = withDefaults(defineProps<{ kind?: 'forbidden' | 'not-found' }>(), {
  kind: 'not-found'
})

const router = useRouter()
const isForbidden = computed(() => props.kind === 'forbidden')
const code = computed(() => (isForbidden.value ? '403' : '404'))
const title = computed(() => (isForbidden.value ? t('无访问权限') : t('页面不存在')))
const description = computed(() =>
  isForbidden.value
    ? t('当前账号无权访问此功能，请联系管理员。')
    : t('页面不存在或已被移除。')
)
</script>

<template>
  <div class="error-page">
    <div class="error-box">
      <div class="error-code">{{ code }}</div>
      <h1 class="error-title">{{ title }}</h1>
      <p class="error-desc">{{ description }}</p>
      <div class="error-actions">
        <el-button type="primary" @click="router.replace('/workbench')">{{ $t('返回首页') }}</el-button>
        <el-button text @click="router.back()">{{ $t('返回上一页') }}</el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.error-page {
  height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: var(--app-bg);
}
.error-box {
  width: 100%;
  max-width: 420px;
  text-align: center;
}
.error-code {
  font-size: 48px;
  font-weight: 700;
  line-height: 1;
  letter-spacing: 0;
  color: var(--brand);
  font-family: var(--font-mono);
}
.error-title {
  margin: 16px 0 8px;
  font-size: var(--fs-xl);
  color: var(--text-primary);
}
.error-desc {
  margin: 0;
  font-size: var(--fs-md);
  color: var(--text-muted);
  line-height: 1.6;
}
.error-actions {
  margin-top: 24px;
  display: flex;
  justify-content: center;
  gap: 8px;
}
</style>
