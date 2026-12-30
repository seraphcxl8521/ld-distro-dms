<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '@/api/http'
import {
  createTenantRole,
  updateTenantRole,
  type PermissionItemView,
  type TenantRoleView,
} from '@/api/iam'
import {
  groupPermissions,
  updatePermissionSelection,
  type PermissionGroupLike,
} from '@/utils/rolePermission'

interface Props {
  /** 后端动态下发的权限点目录 */
  permissions: PermissionItemView[]
  /** 当前登录账号已拥有的权限点，用于标注无权限勾选的项 */
  ownedPermissions: string[]
  /** 编辑目标角色；为空表示新增 */
  role: TenantRoleView | null
}

const props = defineProps<Props>()

const emit = defineEmits<{
  saved: []
}>()

const open = defineModel<boolean>('open', { required: true })

const BUILT_IN_ADMIN = 'TENANT_ADMIN'

const form = reactive({
  roleCode: '',
  roleName: '',
})
const selectedCodes = ref<string[]>([])
const submitting = ref(false)

const isEdit = computed(() => props.role !== null)
const isBuiltInAdmin = computed(() => props.role?.roleCode === BUILT_IN_ADMIN)

const permissionGroups = computed<PermissionGroupLike<PermissionItemView>[]>(() =>
  groupPermissions(props.permissions),
)

function resetForm() {
  form.roleCode = props.role?.roleCode ?? ''
  form.roleName = props.role?.roleName ?? ''
  selectedCodes.value = [...(props.role?.permissionCodes ?? [])]
}

watch(open, () => resetForm())

function toggleGroup(group: PermissionGroupLike<PermissionItemView>, checked: boolean) {
  const codes = group.items.map((item) => item.code)
  selectedCodes.value = updatePermissionSelection(selectedCodes.value, codes, checked)
}

async function handleSubmit() {
  const roleName = form.roleName.trim()
  const roleCode = form.roleCode.trim()
  if (!isEdit.value && !roleCode) {
    ElMessage.warning('请填写角色编码')
    return
  }
  if (!roleName) {
    ElMessage.warning('请填写角色名称')
    return
  }
  submitting.value = true
  try {
    if (props.role) {
      await updateTenantRole(props.role.id, { roleName, permissionCodes: selectedCodes.value })
      ElMessage.success('角色已更新')
    } else {
      await createTenantRole({ roleCode, roleName, permissionCodes: selectedCodes.value })
      ElMessage.success('角色已创建')
    }
    open.value = false
    emit('saved')
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '保存角色失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-drawer
    v-model="open"
    :title="isEdit ? '编辑角色' : '新增角色'"
    :size="640"
    :close-on-click-modal="false"
    destroy-on-close
  >
    <div class="role-form">
      <el-alert
        v-if="isBuiltInAdmin"
        type="info"
        show-icon
        :closable="false"
        title="内置租户管理员角色不可修改编码、名称与权限点"
      />
      <el-alert
        v-else
        type="info"
        show-icon
        :closable="false"
        :title="`已选 ${selectedCodes.length} 个权限点`"
      />

      <el-form label-position="top">
        <el-form-item label="角色编码" required>
          <el-input
            v-model="form.roleCode"
            :disabled="isEdit"
            :maxlength="64"
            placeholder="如 ORDER_OPERATOR，创建后不可修改"
            autocomplete="off"
          />
        </el-form-item>
        <el-form-item label="角色名称" required>
          <el-input
            v-model="form.roleName"
            :disabled="isBuiltInAdmin"
            :maxlength="64"
            placeholder="请输入角色名称"
            autocomplete="off"
          />
        </el-form-item>
        <el-form-item label="权限点">
          <div class="permission-groups">
            <!-- 单一复选框组包裹全部分组，避免各组共用同一 v-model 时互相覆盖已选项 -->
            <el-checkbox-group
              v-model="selectedCodes"
              :disabled="isBuiltInAdmin"
              class="permission-group-list"
            >
              <div v-for="group in permissionGroups" :key="group.name" class="permission-group">
                <div class="permission-group-title">{{ group.name }}</div>
                <div class="permission-group-items">
                  <el-checkbox v-for="item in group.items" :key="item.code" :value="item.code">
                    <span>{{ item.displayName }}</span>
                    <span
                      v-if="!ownedPermissions.includes(item.code)"
                      class="permission-own-hint"
                    >（当前账号无此权限点）</span>
                    <span class="permission-code tabular-nums">{{ item.code }}</span>
                  </el-checkbox>
                </div>
              </div>
            </el-checkbox-group>
            <el-empty v-if="permissionGroups.length === 0" description="暂无可用权限点" />
          </div>
        </el-form-item>
      </el-form>
    </div>

    <template #footer>
      <div class="drawer-footer">
        <el-button @click="open = false">取消</el-button>
        <el-button
          v-if="!isBuiltInAdmin"
          type="primary"
          :loading="submitting"
          @click="handleSubmit"
        >
          {{ isEdit ? '保存' : '创建' }}
        </el-button>
      </div>
    </template>
  </el-drawer>
</template>

<style scoped>
.role-form {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.permission-groups {
  display: flex;
  flex-direction: column;
  gap: 12px;
  width: 100%;
  padding: 12px 14px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  background: var(--apple-bg-layout);
}

.permission-group-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  width: 100%;
  font-size: 13px;
  line-height: 1.5;
}

.permission-group-title {
  margin-bottom: 6px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
}

.permission-group-items {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.permission-group-items :deep(.el-checkbox) {
  --el-checkbox-font-size: 13px;
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  height: auto;
  margin-inline-start: 0;
  margin-right: 0;
  white-space: normal;
  line-height: 20px;
  font-size: 13px;
}

.permission-own-hint {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.permission-code {
  margin-left: 6px;
  color: var(--apple-text-tertiary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
