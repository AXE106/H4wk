<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { locale, toggleLocale, t } from '@/i18n'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const formRef = ref<FormInstance>()
const loading = ref(false)
const form = reactive({ username: '', password: '' })

const rules = computed<FormRules>(() => ({
  username: [{ required: true, message: t('请输入用户名'), trigger: 'blur' }],
  password: [{ required: true, message: t('请输入密码'), trigger: 'blur' }]
}))

async function submit(): Promise<void> {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    loading.value = true
    try {
      await userStore.login({ username: form.username, password: form.password })
      ElMessage.success(t('登录成功'))
      const redirect = route.query.redirect as string | undefined
      await router.push(redirect || '/workbench')
    } catch {
      // 错误由请求拦截器统一处理
    } finally {
      loading.value = false
    }
  })
}
</script>

<template>
  <div class="login-page">
    <div class="login-box">
      <div class="brand">
        <span class="brand-glyph">H</span>
        <div class="brand-text">
          <strong>HAWK OPS</strong>
        </div>
      </div>

      <form class="login-form" @submit.prevent="submit">
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
          <el-form-item :label="$t('用户名')" prop="username">
            <el-input
              v-model="form.username"
              :placeholder="$t('输入用户名')"
              autocomplete="username"
              clearable
            />
          </el-form-item>
          <el-form-item :label="$t('密码')" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              :placeholder="$t('输入密码')"
              autocomplete="current-password"
              show-password
              @keyup.enter="submit"
            />
          </el-form-item>
          <el-button type="primary" class="login-button" :loading="loading" @click="submit">
            {{ $t('登录控制台') }}
          </el-button>
        </el-form>
      </form>

    </div>
    <div class="login-corner">
      <button type="button" class="lang-switch" :aria-label="$t('切换语言')" @click="toggleLocale()">
        {{ locale === 'en' ? 'EN' : '中' }}
      </button>

    </div>
  </div>
</template>

<style scoped>
.login-page { display: flex; flex-direction: column; align-items: center; justify-content: center; min-height: 100vh; padding: 24px; background: var(--app-bg); color: var(--text-primary); }
.login-box { width: min(380px, 100%); padding: 32px; border: 1px solid var(--glass-border); border-radius: var(--radius-xl); background: var(--glass-surface); -webkit-backdrop-filter: var(--glass-blur-strong); backdrop-filter: var(--glass-blur-strong); box-shadow: var(--glass-shadow), inset 0 1px 0 var(--glass-highlight); animation: hawk-fade-up var(--motion-slow) var(--ease-enter) both; }
.brand { display: flex; align-items: center; gap: 12px; margin-bottom: 28px; }
.brand-glyph { display: inline-flex; align-items: center; justify-content: center; width: 34px; height: 34px; border: 1px solid var(--brand-border); border-radius: var(--radius-md); background: var(--brand); color: var(--text-on-brand); font-size: 17px; font-weight: 750; line-height: 1; box-shadow: inset 0 1px 0 var(--glass-highlight), 0 2px 5px color-mix(in srgb, var(--brand) 20%, transparent); }
.brand-text { display: flex; flex-direction: column; gap: 3px; }
.brand-text strong { color: var(--text-primary); font-size: var(--font-size-lg); font-weight: 700; letter-spacing: .08em; }
.brand-text span { color: var(--text-muted); font-size: var(--font-size-xs); letter-spacing: .02em; }
.login-form :deep(.el-form-item) { margin-bottom: var(--space-4); }
.login-form :deep(.el-input__wrapper) { min-height: var(--control-h-lg); }
.login-button { width: 100%; height: var(--control-h-lg); margin-top: var(--space-2); font-weight: 620; transition: transform var(--motion-fast) var(--ease-standard), box-shadow var(--motion-fast) var(--ease-standard); }
.login-button:not(.is-disabled):hover { transform: translateY(-1px); box-shadow: 0 5px 12px color-mix(in srgb, var(--brand) 22%, transparent); }
.login-corner { position: absolute; right: 16px; bottom: 14px; display: flex; align-items: center; gap: var(--space-2); color: var(--text-faint); font-size: var(--font-size-xs); }
.lang-switch { padding: 6px 9px; border: 1px solid transparent; border-radius: var(--radius-sm); background: transparent; color: var(--text-muted); cursor: pointer; font: inherit; font-size: var(--font-size-xs); font-weight: 650; line-height: 1; }
.lang-switch:hover { border-color: var(--border-light); background: var(--surface-1); color: var(--text-primary); }
@media (max-width: 480px) { .login-box { padding: 26px 22px; } }
@media (prefers-reduced-transparency: reduce) { .login-box { background: var(--surface-1); -webkit-backdrop-filter: none; backdrop-filter: none; } }
</style>
