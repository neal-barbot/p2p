<template>
  <div class="panel token-bar">
    <div class="left">
      <span class="badge">Bearer Token</span>
      <input v-model="localToken" placeholder="agt_xxx..." @keyup.enter="save" />
    </div>
    <div class="actions">
      <button class="btn primary" @click="save">Save</button>
      <button class="btn" @click="clear">Clear</button>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { getAgentToken, setAgentToken } from '../api/client'

const localToken = ref(getAgentToken())

function save() {
  setAgentToken(localToken.value.trim())
  localStorage.setItem('agent_api_key', localToken.value.trim())
}

function clear() {
  localToken.value = ''
  setAgentToken('')
}
</script>

<style scoped>
.token-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.8rem;
  margin-bottom: 0.9rem;
}
.left {
  flex: 1;
  display: grid;
  gap: 0.35rem;
}
.actions {
  display: flex;
  gap: 0.45rem;
}
@media (max-width: 760px) {
  .token-bar { flex-direction: column; align-items: stretch; }
}
</style>
