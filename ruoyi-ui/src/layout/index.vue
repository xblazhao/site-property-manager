<script>
import { ref, reactive, computed, watch, onBeforeUnmount, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { C } from '@/domain'
import { state, api, num, serverDate, isAdmin, canView, confirmDiscard, menuTitles, projectName, relationName, menuRoutes, systemName, findMenu, visibleMenus, openPage, openDocument, closeTab, closeOtherTabs, showLogin, refreshBootstrap, refreshCaptcha } from '@/domain/workspace'
import router from '@/router'
import useUserStore from '@/store/modules/user'

export default {
  name: 'WuyeApp',
  setup() {
    const account = useUserStore()
    const smallScreen = window.matchMedia('(max-width: 720px)');
    const resizeNav = event => { state.collapsed = event.matches; };
    smallScreen.addEventListener('change', resizeNav);
    onBeforeUnmount(() => smallScreen.removeEventListener('change', resizeNav));
    const passwordVisible = ref(false);
    const login = reactive({ username: '', password: '', captcha: '', error: '', loading: false });
    const passwordForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' });
    const filteredMenus = computed(() => visibleMenus());
    const currentTab = computed(() => state.tabs.find(tab => tab.key === state.active));
    const editorTabs = computed(() => state.tabs.filter(tab => tab.kind === 'edit'));
    const pageContent = ref(null);
    watch(() => state.active, () => { if (pageContent.value) pageContent.value.scrollTop = 0; }, { flush: 'post' });
    const pageMeta = computed(() => ({ schema: C.schemas[state.active], menu: findMenu(state.active) }));
    const dashboardScopes = { propertyDashboard: 'property' };
    const refreshAll = async () => {
      await refreshBootstrap();
      const home = canView('propertyDashboard') ? 'propertyDashboard' : 'todo';
      state.tabs = [{key:home,title:menuTitles[home]}];
      state.active = home;
    };
    const submitLogin = async () => {
      if (login.loading) return;
      login.error = '';
      if (!login.username.trim() || !login.password || !login.captcha) {
        login.error = '请填写账号、密码和验证码';
        return;
      }
      login.loading = true;
      try {
        await account.login({ ...login, captchaId: state.captcha?.id })
        await refreshAll();

      } catch (error) { login.error = error.message; login.captcha = ''; refreshCaptcha(); }
      finally { login.loading = false; }
    };
    const reloadCaptcha = () => { login.captcha = ''; refreshCaptcha(); };
    const clearPassword = () => Object.assign(passwordForm, { oldPassword:'', newPassword:'', confirmPassword:'' });
    const changePassword = async () => {
      if (!passwordForm.oldPassword || !passwordForm.newPassword) return ElMessage.warning('请输入当前密码和新密码');
      if (passwordForm.newPassword !== passwordForm.confirmPassword) return ElMessage.warning('两次输入的新密码不一致');
      try {
        await api('/api/password', { method: 'POST', body: JSON.stringify({ oldPassword: passwordForm.oldPassword, newPassword: passwordForm.newPassword }) });
        state.passwordDialog = false;
        clearPassword();
        showLogin(); ElMessage.success('密码修改成功，请重新登录');
      } catch (error) { ElMessage.error(error.message); }
    };
    const openPasswordDialog = () => { clearPassword(); state.passwordDialog = true; };
    const logout = async () => { if (!await confirmDiscard()) return; try { await account.logOut(); } catch {} showLogin(); };
    const forgot = () => ElMessageBox.alert('请联系系统管理员核实身份后重置密码。系统不会通过短信或邮件发送您的现有密码。', '找回密码', { confirmButtonText: '我知道了' });
    onMounted(async () => {
      sessionStorage.removeItem('wuye_token');
      if (!sessionStorage.getItem('wuye_signed_in')) return refreshCaptcha();
      const route = location.hash.replace(/^#\/?/, '').split('?')[0];
      try {
        await refreshAll();
        if (menuRoutes.has(route)) openPage(menuRoutes.get(route).key);
        if (router.currentRoute.value.name !== state.active) await router.replace({name:state.active});
      }
      catch (error) { if (!state.captcha) showLogin(); }
    });
    const accountDialog = ref(false);
    const accountInfo = computed(() => {
      const user = state.user || {};
      return [
        { label: '姓名', value: user.name },
        { label: '用户名', value: user.username },
        { label: '所属组织', value: user.organizationId ? relationName('organization', user.organizationId) : '系统管理员' },
        { label: '手机号', value: user.phone || '—' },
        { label: '管理层级', value: user.accountLevel },
        { label: '任职岗位', value: user.jobTitles?.join('、') || (isAdmin() ? '系统管理员' : '待分配岗位') }
      ];
    });
    const searchOpen = ref(false), pageSearch = ref(''), searchInput = ref(null);
    const results = computed(() => {
      const query = pageSearch.value.trim().toLowerCase();
      const flatten = (items, parent = '') => items.flatMap(item => item.children
        ? flatten(item.children, item.title) : [{...item, parent}]);
      return flatten(filteredMenus.value).filter(item => (item.parent + item.title).toLowerCase().includes(query));
    });
    const goToResult = item => {
      if (!item) return;
      openPage(item.key);
      searchOpen.value = false;
    };
    const openSearch = () => { pageSearch.value = ''; searchOpen.value = true; };
    const focused = ref(false)
    watch(() => state.user?.id, () => { focused.value = false })
    const warnOnLeave = event => {
      if (!state.tabs.some(tab => tab.dirty || tab.saving)) return
      event.preventDefault()
      event.returnValue = ''
    }
    window.addEventListener('beforeunload', warnOnLeave)
    onBeforeUnmount(() => window.removeEventListener('beforeunload', warnOnLeave))
    const shortcut = event => {
      if (event.key === 'Escape' && !searchOpen.value && !event.defaultPrevented &&
          !event.target.closest?.('input, textarea, select, [role=dialog]') &&
          !document.querySelector('.el-overlay:not([style*="display: none"])')) focused.value = false
      if (event.key === 'Escape' && window.innerWidth <= 720) state.collapsed = true;
      if (state.user && (event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        openSearch();
      }
    };
    window.addEventListener('keydown', shortcut);
    onBeforeUnmount(() => window.removeEventListener('keydown', shortcut));
    const tabsRef = ref(null);
    const stopRouting = router.afterEach((to, from, failure) => {
      if (!failure && state.user && to.meta.module && state.active !== to.meta.module) openPage(to.meta.module)
    })
    onBeforeUnmount(stopRouting)
    const closeAllTabs = async () => {
      if (!await confirmDiscard()) return
      const home = canView('propertyDashboard') ? 'propertyDashboard' : 'todo';
      state.tabs = [{key:home,title:menuTitles[home]}];
      state.active = home;
    };
    const messageBox = ref('unread');
    const messagePanel = ref(null)
    const messages = ref([]);
    const notices = ref([]);
    const loadMessages = async () => {
      try {
        [messages.value, notices.value] = await Promise.all([api('/api/todos?box=todo'),api('/api/notices')]);
        readIds.value = readIds.value.filter(id => messages.value.some(row => row.id === id));
      }
      catch (e) { ElMessage.error(e.message); }
    };
    const viewNotice = async item => {
      messagePanel.value?.hide()
      const { module, recordId } = item
      try {
        if (!recordId || !C.schemas[module] || !canView(module)) throw new Error('该记录已不可用')
        let snapshot = null
        if (!C.schemas[module].workflow) {
          const params = new URLSearchParams({ module, eq_id:recordId, page:1, size:1 })
          const {records} = await api('/api/records?' + params)
          snapshot = records.find(row => row.id === recordId)
          if (!snapshot) throw new Error('该记录已删除或不在当前权限范围内')
        }
        openDocument('view', module, {id:recordId}, {recordId, snapshot})
      } catch(error) { ElMessage.error(error.message) }
    }
    const readIds = ref([]);
    const visibleMessages = computed(() => messageBox.value === 'all' ? messages.value : messages.value.filter(row => !readIds.value.includes(row.id)));
    const viewMessage = row => {
      messagePanel.value?.hide()
      if (!readIds.value.includes(row.id)) readIds.value.push(row.id);
      openDocument('view', row.module, row, { recordId: row.recordId, approvalId: row.id, editable: row.canApprove });
    };
    watch(() => state.user?.username, () => {
      clearPassword();
      accountDialog.value = state.passwordDialog = false;
      readIds.value = [];
      messages.value = [];
      notices.value = [];
      messageBox.value = 'unread';
      passwordVisible.value = false;
      login.password = login.captcha = '';
    });
    watch(() => [state.active, state.user?.username], () => {
      if (!state.user) return;
      const menu = findMenu(currentTab.value?.module || state.active);
      if (menu && !currentTab.value?.kind && router.currentRoute.value.name !== menu.key) router.replace({ name:menu.key });
      tabsRef.value?.querySelector('.active')?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
    }, { flush: 'post' });
    window.addEventListener('wuye:expired', showLogin);
    onBeforeUnmount(() => window.removeEventListener('wuye:expired', showLogin));
    const scrollTabs = step => { if (tabsRef.value) tabsRef.value.scrollBy({ left: step, behavior: 'smooth' }); };
    return {
      state, focused, canView, login, passwordVisible, systemName, closeAllTabs, submitLogin, reloadCaptcha, filteredMenus, currentTab, editorTabs, pageMeta, pageContent,
      dashboardScopes, passwordForm, changePassword, openPasswordDialog, logout, forgot,
      openPage, closeTab, closeOtherTabs, messagePanel, viewNotice, notices, projectName, menuTitles, openDocument, messages, visibleMessages, messageBox, loadMessages, viewMessage, readIds, serverDate, isAdmin, relationName, num,
      accountDialog, accountInfo, tabsRef, scrollTabs, searchOpen, pageSearch, searchInput, results, openSearch, goToResult
    };
  },
}
</script>

<template>
  <section v-if="!state.user" class="login-page">
    <div class="login-card">
      <img class="login-mark" src="/mark.svg" width="58" height="58" alt="">
      <h1 class="login-brand">{{ systemName }}</h1>
      <form @submit.prevent="submitLogin">
        <label class="login-label" for="login-user">用户名或手机号</label>
        <input id="login-user" v-model="login.username" placeholder="请输入用户名或手机号" autocomplete="username" />
        <label class="login-label" for="login-pass">密码</label>
        <div class="password-control">
          <input id="login-pass" v-model="login.password" :type="passwordVisible ? 'text' : 'password'" placeholder="请输入密码" maxlength="128" autocomplete="current-password" />
          <button type="button" :aria-label="passwordVisible ? '隐藏密码' : '显示密码'" @click="passwordVisible = !passwordVisible"><i class="fas" :class="passwordVisible ? 'fa-eye-slash' : 'fa-eye'"></i></button>
        </div>
        <label class="login-label" for="login-captcha">验证码</label>
        <div class="captcha-row">
          <input id="login-captcha" v-model="login.captcha" placeholder="请输入验证码" maxlength="4" />
          <button type="button" class="captcha-image" aria-label="刷新验证码" title="点击刷新验证码" @click="reloadCaptcha"><img v-if="state.captcha" :src="'data:image/svg+xml,'+encodeURIComponent(state.captcha.svg)" alt="验证码" /></button>
        </div>
        <p v-if="login.error" role="alert" class="login-error">{{ login.error }}</p>
        <button class="login-button" type="submit" :disabled="login.loading">{{ login.loading ? '正在登录…' : '登录' }}</button>
        <button type="button" class="forgot" @click="forgot">忘记密码？</button>
      </form>
    </div>
    <p class="login-version">Version 3.1.0</p>
  </section>

  <div v-else class="app-shell" :class="{'focus-mode':focused && !dashboardScopes[state.active]}">
    <header class="app-header">
      <div class="header-left">
        <button class="icon-button" type="button" aria-label="展开或收起导航" :aria-expanded="!state.collapsed" @click="state.collapsed = !state.collapsed"><svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65"><rect x="2" y="4" width="20" height="16" rx="3"/><path d="M9 4v16M5 8h1m-1 4h1"/></svg></button>
        <div class="brand"><img src="/mark.svg" alt="" width="32" height="32"><strong>{{ systemName }}</strong></div>
      </div>
      <div class="header-actions">
        <span class="scope-label" v-if="!isAdmin() && state.collapsed">{{ state.user.organizationName }} · {{ state.user.accountLevel }}</span>
        <button class="page-search" aria-label="搜索功能" @click="openSearch"><el-icon><Search /></el-icon><span>搜索功能</span><kbd>Ctrl K</kbd></button>
        <el-popover ref="messagePanel" trigger="click" placement="bottom-end" :width="420" :show-arrow="false" :offset="6" popper-class="message-panel" @show="loadMessages">
          <template #reference><button class="header-link" type="button" aria-label="消息"><el-icon><Bell /></el-icon><b v-if="state.data.unread" class="notice-dot"></b></button></template>
          <el-tabs v-model="messageBox"><el-tab-pane name="unread" :label="'未读 (' + (messages.length - readIds.length) + ')'" /><el-tab-pane name="all" :label="'全部 (' + messages.length + ')'" /><el-tab-pane name="procurement" label="业务动态" /></el-tabs>
          <template v-if="messageBox==='procurement'">
            <button class="message-row" v-for="item in notices" :key="item.id" @click="viewNotice(item)">
              <strong>{{menuTitles[item.module]}} · {{item.action}}</strong>　{{item.billNo}}<br>
              <small>{{projectName(item.projectId)}}　{{item.createdAt}}</small>
            </button>
            <div v-if="!notices.length" class="message-empty">暂无业务动态</div>
          </template>
          <template v-else>
          <button class="message-row" v-for="row in visibleMessages" :key="row.id" @click="viewMessage(row)">{{ row.flowName }} · {{ row.title || row.billNo }}</button>
          <div v-if="!visibleMessages.length" class="message-empty"><i class="fas fa-bell-slash"></i>暂无数据</div>
          </template>
        </el-popover>
        <el-dropdown placement="bottom-end" :show-arrow="false">
          <button class="user-chip" type="button"><b class="initial">{{ state.user.name?.slice(0,1) }}</b><span>{{ state.user.name }}</span><i class="chip-caret fas fa-chevron-down"></i></button>
          <template #dropdown>
            <el-dropdown-menu class="account-menu">
              <el-dropdown-item @click="accountDialog = true"><el-icon><User /></el-icon>账户信息</el-dropdown-item>
              <el-dropdown-item @click="openPasswordDialog"><el-icon><Key /></el-icon>修改密码</el-dropdown-item>
              <el-dropdown-item @click="logout"><el-icon><SwitchButton /></el-icon>退出</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>
    <div class="app-body">
      <button v-if="!state.collapsed" class="navigation-scrim" aria-label="关闭导航" @click="state.collapsed = true"></button>
      <aside class="sidebar" :class="{ compact: state.collapsed }">
        <div class="job-caption" v-if="!isAdmin() && !state.collapsed">
          <strong>{{state.user.organizationName}}</strong>
          <small>{{state.user.jobTitles?.join(' · ') || '暂未分配岗位'}}</small>
        </div>
        <el-menu class="main-menu" :collapse="state.collapsed" :collapse-transition="false" :default-active="currentTab?.returnTo || state.active" unique-opened @select="openPage">
          <template v-for="entry in filteredMenus" :key="entry.key || entry.title">
            <li v-if="entry.key === 'todo'" class="nav-section" role="presentation">工作台</li>
            <li v-if="entry.title === '项目与客户' || entry.admin" class="nav-section" role="presentation">{{ entry.admin ? '管理' : '业务' }}</li>
            <nav-item :entry="entry" />
          </template>
        </el-menu>
      </aside>
      <main class="main-area">
        <div v-if="state.tabs.length > 1" class="workspace-tabs-wrap">
          <button class="tab-arrow" type="button" aria-label="左移" @click="scrollTabs(-240)"><i class="fas fa-chevron-left"></i></button>
          <div ref="tabsRef" class="workspace-tabs">
            <button v-for="tab in state.tabs" :key="tab.key" type="button" class="workspace-tab" :class="{ active: state.active === tab.key }" @click="state.active = tab.key">
              <span>{{ tab.title }}<span v-if="tab.dirty" class="dirty-dot" aria-label="未保存"> •</span></span>
              <i class="tab-close fas fa-times" role="button" :aria-label="'关闭' + tab.title" @click.stop="closeTab(tab.key)"></i>
            </button>
          </div>
          <button class="tab-arrow" type="button" aria-label="右移" @click="scrollTabs(240)"><i class="fas fa-chevron-right"></i></button>
          <el-dropdown trigger="click">
            <button class="tab-arrow" type="button" aria-label="标签页操作"><i class="fas fa-ellipsis-v"></i></button>
            <template #dropdown><el-dropdown-menu>
              <el-dropdown-item @click="closeOtherTabs">关闭其它</el-dropdown-item>
              <el-dropdown-item @click="closeAllTabs">关闭全部</el-dropdown-item>
            </el-dropdown-menu></template>
          </el-dropdown>
        </div>
        <div ref="pageContent" class="page-content">
          <div v-if="!dashboardScopes[state.active]" class="page-title">
            <button v-if="currentTab?.kind" aria-label="返回上一页" @click="closeTab(currentTab.key)"><el-icon><ArrowLeft /></el-icon></button>
            <h1>{{ currentTab?.title }}</h1>
            <div class="purchase-guide" v-if="state.active==='purchases' || state.active==='materialPayments'">
              <strong :class="{current:state.active==='purchases'}">1　采购事前审批</strong>
              <span>→　验收入库　→</span><strong :class="{current:state.active==='materialPayments'}">2　收货付款事后审批</strong>
              <el-button v-if="state.active==='purchases' && canView('materialPayments')" link @click="openPage('materialPayments')">查看物资付款 ↗</el-button>
              <el-button v-if="state.active==='materialPayments' && canView('purchases')" link @click="openPage('purchases')">查看采购收货 ↗</el-button>
            </div>
            <button class="focus-toggle" type="button" :aria-pressed="focused" @click="focused=!focused"
              :title="focused ? '恢复导航和标签页' : '隐藏导航和标签页，扩大工作区'">
              <el-icon><FullScreen v-if="!focused"/><Close v-else/></el-icon>{{ focused ? '退出专注' : '专注模式' }}
            </button>
          </div>
          <component v-for="tab in editorTabs" :is="tab.module === 'workflowFlow' ? 'workflow-page' : 'generic-list'" v-show="state.active === tab.key" :key="tab.key" :schema-key="tab.module" :editor-tab="tab" />
          <workflow-detail v-if="currentTab?.kind === 'view'" :key="currentTab.key" :module="currentTab.module" :record-id="currentTab.recordId" :approval-id="currentTab.approvalId" :snapshot="currentTab.snapshot" :editable="currentTab.editable" @close="closeTab(currentTab.key)" />
          <router-view v-else-if="!currentTab?.kind" v-slot="{Component, route}">
            <component v-if="route.meta.module === state.active" :is="Component" :key="state.active" />
          </router-view>
        </div>
      </main>
    </div>
    <el-dialog v-model="searchOpen" class="jump-dialog" width="min(500px,94vw)" title="搜索功能" @opened="searchInput?.focus()">
      <el-input ref="searchInput" v-model="pageSearch" placeholder="输入功能名称，按回车打开首项" clearable @keyup.enter="goToResult(results[0])"/>
      <div class="jump-results">
        <button v-for="item in results" :key="item.key" @click="goToResult(item)">{{ item.title }}<span>{{ item.parent }}</span></button>
        <p v-if="!results.length">没有匹配的功能</p>
      </div>
    </el-dialog>
    <el-dialog v-model="accountDialog" title="账户信息" width="460px">
      <div class="account-grid"><template v-for="item in accountInfo" :key="item.label"><span>{{ item.label }}</span><strong>{{ item.value }}</strong></template></div>
      <template #footer><el-button type="primary" @click="accountDialog = false">关闭</el-button></template>
    </el-dialog>
    <el-dialog v-model="state.passwordDialog" title="修改密码" width="520px">
      <el-form :model="passwordForm" label-width="100px">
        <el-form-item label="当前密码" required><el-input v-model="passwordForm.oldPassword" type="password" show-password autocomplete="current-password" /></el-form-item>
        <el-form-item label="新密码" required><el-input v-model="passwordForm.newPassword" placeholder="15 至 128 位" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item label="确认新密码" required><el-input v-model="passwordForm.confirmPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="state.passwordDialog = false">取消</el-button><el-button type="primary" @click="changePassword">确认修改</el-button></template>
    </el-dialog>
  </div>
</template>
