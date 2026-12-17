<template>
  <div>
    <PageHeader
      title="会员信息"
      description="查看会员的基本信息：会员号、姓名、手机号、性别、注册时间。已注销会员不在列表中显示。"
    >
      <template #actions>
        <el-button link type="primary" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-card shadow="never" class="filter-card">
      <el-form inline @submit.prevent="load">
        <el-form-item label="搜索会员">
          <el-input
            v-model="keyword"
            clearable
            placeholder="会员号 / 姓名 / 手机号"
            style="width: 260px"
            @keyup.enter="load"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="load">查询</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <b>会员列表（{{ members.length }}）</b>
          <span class="muted">仅展示基本资料</span>
        </div>
      </template>
      <el-table :data="members" size="small" stripe empty-text="没有匹配的会员">
        <el-table-column prop="memberNo" label="会员号" width="120" />
        <el-table-column prop="name" label="姓名" width="140" />
        <el-table-column prop="phone" label="手机号" min-width="150">
          <template #default="{ row }">{{ row.phone || '—' }}</template>
        </el-table-column>
        <el-table-column prop="gender" label="性别" width="90">
          <template #default="{ row }">{{ row.gender || '—' }}</template>
        </el-table-column>
        <el-table-column label="注册时间" min-width="170">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import PageHeader from '../../components/PageHeader.vue'
import { searchMembers } from '../../api/member'
import { formatDateTime } from '../../utils/format'

const keyword = ref('')
const members = ref([])

async function load() {
  try {
    const page = await searchMembers(keyword.value.trim())
    members.value = page.items || []
  } catch (e) {
    members.value = []
  }
}

onMounted(load)
</script>

<style scoped>
.filter-card {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.muted {
  color: #909399;
  font-size: 12px;
}
</style>
