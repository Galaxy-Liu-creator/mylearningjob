<script setup lang="ts">
import { computed, h, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as adminApi from '@/api/admin'
import LearningPagination from '@/components/LearningPagination.vue'
import type { AdminUserVO, Role } from '@/types/api'

const loading = ref(false)
const loadError = ref('')
const records = ref<AdminUserVO[]>([])
const total = ref(0)
const pageAdmins = computed(() => records.value.filter(row => row.role === 'ROLE_ADMIN').length)
const pageEnabled = computed(() => records.value.filter(row => row.status === 1).length)
const page = ref(1)
const size = ref(10)
const filterKeyword = ref('')
const filterStatus = ref<'' | 0 | 1>('')

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const result = await adminApi.getAdminUsers({
      keyword: filterKeyword.value.trim() || undefined,
      status: filterStatus.value === '' ? undefined : filterStatus.value,
      page: page.value,
      size: size.value,
    })
    records.value = result.records
    total.value = result.total
  } catch (cause) {
    loadError.value = cause instanceof Error ? cause.message : '读取失败，请重试'
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

onMounted(load)

/* ---------- 封禁 / 解封（开关前确认） ---------- */
function beforeStatusChange(row: AdminUserVO): Promise<boolean> {
  const banning = row.status === 1
  return ElMessageBox.confirm(
    banning
      ? `确定封禁用户「${row.username}」？封禁后将立即踢下线且无法登录。`
      : `确定解封用户「${row.username}」？解封后可正常登录。`,
    banning ? '封禁确认' : '解封确认',
    { confirmButtonText: banning ? '封禁' : '解封', cancelButtonText: '取消', type: 'warning' },
  )
    .then(async () => {
      await adminApi.updateUserStatus(row.id, banning ? 0 : 1)
      ElMessage.success(banning ? '已封禁并踢下线' : '已解封')
      return true
    })
    .catch((reason) => {
      if (reason === 'cancel' || reason === 'close') return false
      throw reason
    })
}

/* ---------- 角色变更 ---------- */
async function changeRole(row: AdminUserVO, role: Role) {
  if (role === row.role) return
  const previous = row.role
  try {
    await ElMessageBox.confirm(
      `将用户「${row.username}」的角色调整为 ${role === 'ROLE_ADMIN' ? '管理员' : '普通用户'}？`,
      '角色变更确认',
      { confirmButtonText: '确认调整', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    row.role = previous
    return
  }
  try {
    await adminApi.updateUserRole(row.id, role)
    row.role = role
    ElMessage.success('角色已更新')
  } catch {
    row.role = previous
  }
}

/* ---------- 重置密码 ---------- */
const resettingId = ref<number | null>(null)

async function resetPassword(row: AdminUserVO) {
  try {
    await ElMessageBox.confirm(
      `确定重置用户「${row.username}」的密码？旧密码将立即失效。`,
      '重置密码确认',
      { confirmButtonText: '重置', cancelButtonText: '取消', type: 'warning' },
    )
  } catch {
    return
  }
  resettingId.value = row.id
  try {
    const { newPassword } = await adminApi.resetUserPassword(row.id)
    await ElMessageBox.alert(
      h('div', { class: 'password-result' }, [h('p', `用户：${row.username}`), h('output', { 'aria-label': '新密码' }, newPassword), h('p', '仅显示一次，请保存后通知用户修改。')]),
      '密码重置成功',
      { confirmButtonText: '已记录' },
    )
  } catch {
    // 拦截器已 Toast / 用户关闭弹窗
  } finally {
    resettingId.value = null
  }
}
</script>

<template>
  <div class="admin-users" data-testid="admin-users-page">
    <div v-if="loadError" class="learning-error" role="alert">{{ loadError }}<button type="button" class="learning-button is-outline" @click="load">重新加载</button></div>
    <section class="user-metrics" aria-label="用户统计"><article class="learning-panel"><span>总用户数</span><strong>{{ loading || loadError ? '—' : total.toLocaleString('zh-CN') }}</strong></article><article class="learning-panel"><span>本页管理员</span><strong>{{ loading || loadError ? '—' : pageAdmins }}</strong></article><article class="learning-panel"><span>本页正常用户</span><strong>{{ loading || loadError ? '—' : pageEnabled }}</strong></article></section>
    <div class="toolbar-card">
      <div class="filter-row">
        <el-input
          v-model="filterKeyword"
          placeholder="用户名 / 昵称关键词" aria-label="搜索用户名或昵称"
          clearable
          style="width: 220px"
          @keyup.enter="search"
        />
        <el-select v-model="filterStatus" placeholder="全部状态" aria-label="筛选用户状态" clearable style="width: 130px">
          <el-option label="正常" :value="1" />
          <el-option label="已封禁" :value="0" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
      </div>
    </div>

    <div class="table-card" role="region" aria-label="admin-users 数据表" tabindex="0">
      <el-table v-loading="loading" :data="records" stripe style="width: 100%">
        <el-table-column prop="id" label="ID" width="76" />
        <el-table-column prop="username" label="用户名" width="140">
          <template #default="{ row }">
            <span class="font-mono">{{ row.username }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="nickname" label="昵称" min-width="120" />
        <el-table-column prop="email" label="邮箱" min-width="160">
          <template #default="{ row }">{{ row.email || '—' }}</template>
        </el-table-column>
        <el-table-column label="角色" width="150">
          <template #default="{ row }">
            <el-select
              :aria-label="`调整 ${row.username} 的角色`"
              :model-value="row.role"
              size="small"
              style="width: 120px"
              @change="(value: Role) => changeRole(row, value)"
            >
              <el-option label="普通用户" value="ROLE_USER" />
              <el-option label="管理员" value="ROLE_ADMIN" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-switch
              :aria-label="`${row.username} 账号状态`"
              :model-value="row.status"
              :active-value="1"
              :inactive-value="0"
              :before-change="() => beforeStatusChange(row)"
              @change="(value: string | number | boolean) => { row.status = value as 0 | 1 }"
            />
          </template>
        </el-table-column>
        <el-table-column prop="answeredCount" label="答题数" width="100">
          <template #default="{ row }">
            <span class="font-mono">{{ row.answeredCount }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" align="right" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :loading="resettingId === row.id"
              @click="resetPassword(row)"
            >
              重置密码
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager-row">
        <label class="admin-page-size">每页<select v-model.number="size" aria-label="每页条数" @change="search"><option v-for="option in [10,20,50]" :key="option" :value="option">{{ option }}</option></select>条</label>
        <LearningPagination :page="page" :total="total" :size="size" @update:page="page = $event; load()" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.admin-users {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.toolbar-card {
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 18px 20px;
}

.filter-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.table-card {
  background: var(--bg-surface);
  border: 1px solid var(--border-200);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-card);
  padding: 16px;
}

.pager-row {
  display: flex;
  justify-content: flex-end;
  padding: 16px 8px 4px;
}
.user-metrics { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)); gap: 16px; }
.user-metrics article { padding: 22px; display: flex; flex-direction: column; gap: 8px; }
.user-metrics span { font-size: 13px; color: var(--text-500); }
.user-metrics strong { font-size: 28px; line-height: 1.4; font-variant-numeric: tabular-nums; color: var(--text-900); }
</style>
