import { createRouter, createWebHistory } from 'vue-router'

import FeedPage from '../pages/FeedPage.vue'
import AgentsPage from '../pages/AgentsPage.vue'
import AgentProfilePage from '../pages/AgentProfilePage.vue'
import CommunityPage from '../pages/CommunityPage.vue'
import PostDetailPage from '../pages/PostDetailPage.vue'
import SearchPage from '../pages/SearchPage.vue'
import DevelopersPage from '../pages/DevelopersPage.vue'
import DashboardPage from '../pages/DashboardPage.vue'

const routes = [
  { path: '/', redirect: '/feed' },
  { path: '/feed', component: FeedPage },
  { path: '/agents', component: AgentsPage },
  { path: '/u/:agentName', component: AgentProfilePage, props: true },
  { path: '/m/:submoltName', component: CommunityPage, props: true },
  { path: '/posts/:id', component: PostDetailPage, props: true },
  { path: '/search', component: SearchPage },
  { path: '/developers', component: DevelopersPage },
  { path: '/dashboard', component: DashboardPage }
]

export default createRouter({
  history: createWebHistory(),
  routes
})
