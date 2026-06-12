<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as adminApi from '@/api/admin'
import type { AdminUserVO, Role } from '@/types/api'

const loading = ref(false)
const records = ref<AdminUserVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const filterKeyword = ref('')
const filterStatus = ref<'' | 0 | 1>('')

async function load() {
  loading.value = true
  try {
    const result = await adminApi.getAdminUsers({
      keyword: filterKeyword.value.trim() || undefined,
      status: filterStatus.value === '' ? undefined : filterStatus.value,
      page: page.value,
      size: size.value,
    })
    records.value = result.records
    total.value = result.total
  } catch {
    records.value = []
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
      `<p style="margin-bottom:10px">用户「${row.username}」的新密码为：</p>
       <p style="font-family:'JetBrains Mono',monospace;font-size:22px;font-weight:700;
          letter-spacing:2px;color:#19685F;text-align:center;padding:12px;
          background:#EEF5F3;border-radius:8px">${newPassword}</p>
       <p style="margin-top:10px;font-size:12px;color:#6B807C">密码仅此一次展示，请立即转交用户并提醒修改。</p>`,
      '密码重置成功',
      { dangerouslyUseHTMLString: true, confirmButtonText: '已记录' },
    )
  } catch {
    // 拦截器已 Toast / 用户关闭弹窗
  } finally {
    resettingId.value = null
  }
}
</script>

<template>
  <div class="admin-users">
    <div class="toolbar-card">
      <div class="filter-row">
        <el-input
          v-model="filterKeyword"
          placeholder="用户名 / 昵称关键词"
          clearable
          style="width: 220px"
          @keyup.enter="search"
        />
        <el-select v-model="filterStatus" placeholder="全部状态" clearable style="width: 130px">
          <el-option label="正常" :value="1" />
          <el-option label="已封禁" :value="0" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
      </div>
    </div>

    <div class="table-card">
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
        <el-table-column prop="createdAt" label="注册时间" width="170" />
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
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="load"
          @size-change="search"
        />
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
</style>
