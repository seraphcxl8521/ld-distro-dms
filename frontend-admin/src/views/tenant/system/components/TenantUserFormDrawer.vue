<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '@/api/http'
import type { EntityId } from '@/api/types'
import {
  createTenantUser,
  updateTenantUser,
  type TenantRoleView,
  type TenantUserView,
} from '@/api/iam'

interface Props {
  /** 可选角色列表（来自 /roles 接口） */
  roles: TenantRoleView[]
  /** 角色列表加载失败时的提示 */
  rolesError?: string
  /** 编辑目标账号；为空表示新增 */
  user: TenantUserView | null
}

const props = withDefaults(defineProps<Props>(), {
  rolesError: '',
})

const emit = defineEmits<{
  saved: []
}>()

const open = defineModel<boolean>('open', { required: true })

const form = reactive({
  username: '',
  password: '',
  mobile: '',
  roleIds: [] as EntityId[],
})
const submitting = ref(false)

const isEdit = computed(() => props.user !== null)

const roleOptions = computed(() =>
  props.roles.map((role) => ({
    label: `${role.roleName}（${role.roleCode}）`,
    value: role.id,
  })),
)

function resetForm() {
  form.username = props.user?.username ?? ''
  form.password = ''
  // 编辑时列表只返回脱敏手机号：留空表示保持原手机号不变
  form.mobile = ''
  form.roleIds = (props.user?.roles ?? []).map((role) => role.id)
}

watch(open, () => resetForm())

function validatePassword(value: string): boolean {
  if (value.length < 8 || value.length > 64) {
    ElMessage.warning('密码长度须为 8~64 位')
    return false
  }
  if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) {
    ElMessage.warning('密码必须同时包含字母和数字')
    return false
  }
  return true
}

async function handleSubmit() {
  const mobile = form.mobile.trim()
  if (mobile && !/^1[3-9]\d{9}$/.test(mobile)) {
    ElMessage.warning('手机号格式不正确')
    return
  }
  submitting.value = true
  try {
    if (props.user) {
      // mobile 不传表示后端保持原手机号不变
      await updateTenantUser(props.user.id, {
        mobile: mobile || undefined,
        roleIds: form.roleIds,
      })
      ElMessage.success('租户运营账号已更新')
    } else {
      const username = form.username.trim()
      if (!username) {
        ElMessage.warning('请填写账号')
        return
      }
      if (!form.password) {
        ElMessage.warning('请填写初始密码')
        return
      }
      if (!validatePassword(form.password)) return
      await createTenantUser({
        username,
        password: form.password,
        mobile: mobile || undefined,
        roleIds: form.roleIds,
      })
      ElMessage.success('租户运营账号已创建')
    }
    open.value = false
    emit('saved')
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '保存租户运营账号失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-drawer
    v-model="open"
    :title="isEdit ? '编辑租户运营账号' : '新增租户运营账号'"
    :size="640"
    :close-on-click-modal="false"
    destroy-on-close
  >
    <div class="user-form">
      <el-form label-position="top">
        <el-form-item label="账号" required>
          <el-input
            v-model="form.username"
            :disabled="isEdit"
            :maxlength="64"
            placeholder="请输入登录账号"
            autocomplete="off"
          />
        </el-form-item>
        <el-form-item v-if="!isEdit" label="初始密码" required>
          <el-input
            v-model="form.password"
            type="password"
            show-password
            :maxlength="64"
            placeholder="请输入初始密码"
            autocomplete="new-password"
          />
          <div class="form-hint">长度 8~64 位，须同时包含字母和数字</div>
        </el-form-item>
        <el-form-item :label="isEdit ? '手机号' : '手机号（可选）'">
          <el-input
            v-model="form.mobile"
            :maxlength="11"
            placeholder="请输入 11 位手机号"
            autocomplete="off"
          />
          <div v-if="isEdit" class="form-hint">留空则保持原手机号不变</div>
        </el-form-item>
        <el-form-item label="分配角色">
          <el-alert
            v-if="props.rolesError"
            type="error"
            show-icon
            :closable="false"
            :title="props.rolesError"
            class="roles-error"
          />
          <el-select
            v-model="form.roleIds"
            multiple
            clearable
            placeholder="请选择角色（可多选）"
            no-data-text="暂无可用角色"
            style="width: 100%"
          >
            <el-option
              v-for="option in roleOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
      </el-form>
    </div>

    <template #footer>
      <div class="drawer-footer">
        <el-button @click="open = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ isEdit ? '保存' : '创建' }}
        </el-button>
      </div>
    </template>
  </el-drawer>
</template>

<style scoped>
.user-form {
  display: flex;
  flex-direction: column;
}

.roles-error {
  margin-bottom: 8px;
}

.form-hint {
  width: 100%;
  margin-top: 4px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
