import { expect, test } from '@playwright/test';

// 在连接到测试数据库的前端运行。每次仅清理本用例新建的库。
test('两个工作区会话共用库，改名、取消删除和同名库互不干扰', async ({ page, browser, baseURL }) => {
  const other = await browser.newContext({ baseURL });
  const member = await other.newPage();
  const name = '共享验收-' + crypto.randomUUID();
  const created = new Set<string>();
  try {
    await page.goto('/record-kbs');
    for (let index = 0; index < 2; index++) {
      await page.getByRole('button', { name: '新建知识库' }).click();
      await page.getByLabel('库名称').fill(' ' + name + ' ');
      await page.getByRole('button', { name: '保存' }).click();
      await expect(page).toHaveURL(/\/record-kbs\/\d+$/);
      created.add(new URL(page.url()).pathname);
      await expect(page.getByRole('heading', { name, exact: true })).toBeVisible();
      await page.getByRole('link', { name: '返回知识库列表' }).click();
    }
    expect(created.size).toBe(2);
    const [first, second] = [...created];
    await member.goto('/record-kbs');
    await expect(member.locator('main').getByRole('link', { name: new RegExp(name) })).toHaveCount(2);
    await member.goto(first);
    for (const status of ['待索引', '索引中', '可检索', '索引失败']) {
      await expect(member.getByText(status, { exact: true }).locator('..').locator('dd')).toHaveText('0');
    }
    await expect(member.getByRole('button', { name: '新增记录' })).toBeVisible();
    await expect(member.getByRole('button', { name: '导入 Excel' })).toBeVisible();
    await member.getByRole('button', { name: '编辑知识库' }).click();
    await member.getByLabel('库名称').fill(name + '-改名');
    await member.getByLabel('说明').fill('更新后的说明');
    await member.getByRole('button', { name: '保存' }).click();
    await expect(member.getByRole('heading', { name: name + '-改名' })).toBeVisible();
    await page.goto(first);
    await expect(page.getByText('更新后的说明')).toBeVisible();
    await page.getByRole('button', { name: '删除知识库' }).click();
    await expect(page.getByText('确定删除“' + name + '-改名”及其中的 0 条记录？')).toBeVisible();
    await page.getByRole('button', { name: '取消' }).click();
    await page.reload();
    await expect(page.getByRole('heading', { name: name + '-改名' })).toBeVisible();
    await page.getByRole('button', { name: '删除知识库' }).click();
    await page.getByRole('button', { name: '确定删除' }).click();
    await expect(page).toHaveURL(/\/record-kbs$/);
    await member.goto(first);
    await expect(member.getByRole('alert')).toContainText('不存在');
    await member.goto(second);
    await expect(member.getByRole('heading', { name, exact: true })).toBeVisible();
  } finally {
    for (const path of created) {
      await page.request.delete('/api' + path);
    }
    await other.close();
  }
});
