/**
 * V6 专属断言：从 v6/verify.mjs 原样搬过来，验证共享 harness 与旧脚本等价。
 * 共享 harness 管通用不变量，这里只放「本版特有的规则」。
 */
export default {
  screens: ['security', 'preference', 'categories', 'edit'],

  interactions: [
    '侧栏切换',
    '字号预览',
    '亮/暗主题',
    '目录筛选',
    '编辑态选择',
    '安全删除弹窗',
    '邮箱绑定展开/取消',
    'CSS zoom 0.8 / 1.25',
  ],

  /** 每屏布局断言（security 的区块顺序、preference 的画框装饰） */
  async perScreen({ page, screen, fail, result }) {
    if (screen === 'security') {
      result.security = await page.evaluate(() => {
        const rect = (s) => {
          const r = document.querySelector(s).getBoundingClientRect();
          return { left: r.left, right: r.right, top: r.top, bottom: r.bottom };
        };
        return {
          password: rect('#security .password-area'),
          policy: rect('#security .password-guidance'),
          email: rect('#security .email-binding'),
          logs: rect('#security .login-area'),
          verticalRule: getComputedStyle(document.querySelector('.password-guidance')).borderLeftWidth,
          horizontalRule: getComputedStyle(document.querySelector('.email-binding')).borderTopWidth,
        };
      });
      if (result.security.email.top < Math.max(result.security.password.bottom, result.security.policy.bottom) - 1)
        fail('邮箱绑定未在密码/密码要求下方');
      if (result.security.email.bottom > result.security.logs.top + 1) fail('邮箱绑定未在登录记录之前');
      if (result.security.horizontalRule !== '1px' || result.security.verticalRule !== '1px') fail('分隔线缺失');
    }

    if (screen === 'preference') {
      result.preview = await page.evaluate(() => {
        const p = document.querySelector('.reading-float');
        const s = getComputedStyle(p);
        const r = p.getBoundingClientRect();
        const a = p.parentElement.getBoundingClientRect();
        return { radius: s.borderRadius, shadow: s.boxShadow, leftGap: r.left - a.left, rightGap: a.right - r.right, topGap: r.top - a.top };
      });
      if ((await page.locator('#preference .frame-corner').count()) !== 4) fail('画框角花不是 4 个');
      if ((await page.locator('#preference .frame-crest').count()) !== 1) fail('画框徽饰不是 1 个');
      if (result.preview.radius === '0px' || result.preview.shadow === 'none' || result.preview.leftGap < 12 || result.preview.rightGap < 12)
        fail('阅读预览未浮起（圆角/投影/四周留白不足）');
    }
  },

  /** 交互回归 + CSS zoom */
  async after({ page, base, shot, record, fail, targetDir }) {
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.goto(`${base}/index.html`);

    await page.locator('.side [data-screen="preference"]').click();
    await page.locator('[data-group="字号"][data-value="特大"]').click();
    if ((await page.locator('#preview-scale').textContent()) !== '120%') fail('字号预览未跟随');
    await page.locator('.theme-choice[data-theme="dark"]').click();
    if (!(await page.locator('html').evaluate((e) => e.classList.contains('dark')))) fail('暗色主题未生效');
    await page.evaluate(() => document.documentElement.classList.add('capture'));
    await page.locator('[data-group="字号"][data-value="标准"]').click();
    await shot('preference-dark-1440.png');

    const cardRect = await page.locator('.reading-float').boundingBox();
    await shot('reading-card-dark-detail.png', {
      fullPage: false,
      clip: { x: cardRect.x - 14, y: cardRect.y - 14, width: cardRect.width + 28, height: cardRect.height + 28 },
    });
    await page.locator('[data-action="toggle-theme"]').click();
    await shot('reading-card-light-detail.png', {
      fullPage: false,
      clip: { x: cardRect.x - 14, y: cardRect.y - 14, width: cardRect.width + 28, height: cardRect.height + 28 },
    });
    await page.locator('[data-action="toggle-theme"]').click();
    await page.locator('[data-action="toggle-theme"]').click();

    await page.locator('.side [data-screen="categories"]').click();
    await page.locator('#categories .tree-search').fill('英语');
    if (await page.locator('#categories .course-group').isVisible()) fail('目录筛选未生效');
    await page.locator('#categories .tree-search').fill('');
    await page.locator('#categories .chapter-name').click();
    if (!(await page.locator('#edit').isVisible())) fail('章节选择未进入编辑态');
    await page.locator('#edit [data-action="delete-category"]').click();
    if (!(await page.locator('dialog').isVisible())) fail('删除未弹确认框');
    await page.locator('dialog button').click();

    await page.locator('.side [data-screen="security"]').click();
    await page.locator('[data-action="bind"]').click();
    if (!(await page.locator('#bind-email').isVisible())) fail('绑定区未展开');
    await page.locator('[data-action="cancel-bind"]').click();
    await page.locator('#new-pwd').fill('Design_Example#17');
    if (!(await page.locator('#strength').isVisible())) fail('密码强度未显示');
    await page.locator('#new-pwd').fill('');
    await page.locator('#new-pwd').blur();
    if (await page.locator('#strength').isVisible()) fail('密码强度未隐藏');
    await shot('security-1440.png');

    for (const z of [0.8, 1.25]) {
      await page.locator('.side [data-screen="categories"]').click();
      await page.evaluate((zoom) => {
        document.documentElement.style.zoom = zoom;
      }, z);
      const metrics = await page.evaluate(() => ({
        sw: document.documentElement.scrollWidth,
        w: document.documentElement.clientWidth,
        zoom: document.documentElement.style.zoom,
      }));
      record({ zoom: z, screen: 'categories', ...metrics });
      await shot(`categories-zoom-${z}.png`);
    }
  },
};
