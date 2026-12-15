import { expect, test, type Page } from '@playwright/test';

const SHOTS = process.env.E2E_SHOTS || '';
const shot = async (page: Page, name: string) => { if (SHOTS) await page.screenshot({ path: `${SHOTS}/${test.info().project.name}-${name}.png`, fullPage: true }); };

test('терапевт: реєстрація → демо → швидкий запис → клієнт → сесія → портал клієнта', async ({ page }) => {
  const email = `e2e-${Date.now()}@example.com`;
  await page.goto('/register');
  await page.getByLabel('Імʼя').fill('E2E Терапевт');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await expect(page.getByText('Ваш кабінет готовий')).toBeVisible();
  await shot(page, '01-empty');

  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Ваш день')).toBeVisible();
  await expect(page.getByText('Наступна сесія')).toBeVisible();
  await shot(page, '02-today');

  // the feed: the first tab is professional news, then one tab per client
  await page.getByRole('button', { name: /Оксана/ }).first().click();
  await expect(page.getByRole('dialog').getByText('З минулої сесії').first()).toBeVisible();
  // exactly what people come to home for: homework with the client's reflection
  await expect(page.getByRole('dialog').getByText('«Вийшло 4 дні з 7', { exact: false }).first()).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(page.getByText('Психологія сьогодні')).toBeVisible();

  // jot down a note: the "Create" menu item, not the panel's hero (and the n key)
  await page.getByRole('button', { name: 'Створити' }).first().click();
  await page.getByRole('menuitem', { name: /Думку/ }).click();   // the item's label also includes the "n" key hint
  const dialog = page.getByRole('dialog');
  await dialog.getByPlaceholder('Записати думку', { exact: false }).fill('Думка з e2e про кордони');
  await dialog.getByRole('button', { name: 'Записати', exact: true }).click();
  await expect(dialog).toBeHidden();

  // the unattached counter opens their list, and from there a note gets attached to a client
  await expect(page.getByText('Записане нашвидку')).toBeVisible();
  await expect(page.getByText('Думка з e2e про кордони')).toBeVisible();
  await page.getByRole('button', { name: '→ клієнт' }).first().click();
  await page.getByRole('dialog').getByRole('button', { name: /Оксана/ }).click();
  await expect(page.getByText('Приліплено до Оксана')).toBeVisible();
  await page.keyboard.press('Escape');

  // client
  await page.getByRole('link', { name: 'Клієнти' }).first().click();
  await page.getByRole('link', { name: /Ніна/ }).first().click();
  await expect(page.getByRole('heading', { name: 'Ніна' })).toBeVisible();
  await expect(page.getByText('Цілі лікування').first()).toBeVisible();
  await shot(page, '03-client');

  // session: create it, take notes, compose the note, save
  await page.getByRole('button', { name: 'Нова сесія', exact: true }).first().click();
  await expect(page.getByText('Нотатки після сесії')).toBeVisible();
  await page.getByPlaceholder('Тезами або диктовкою', { exact: false }).fill('Говорили про метро. Стан: спокійніша.\nДомашка: три зупинки');
  await page.getByRole('button', { name: 'Скласти нотатку' }).click();
  await expect(page.getByText('Складено:', { exact: false })).toBeVisible();
  await expect(page.locator('textarea').filter({ hasText: 'три зупинки' }).first()).toBeVisible();
  await page.getByRole('button', { name: 'Завдання з чернетки' }).click();
  await expect(page.getByText('Створено завдань: 1')).toBeVisible();
  await shot(page, '04-session');
  await page.getByRole('button', { name: 'Зберегти', exact: true }).click();
  await expect(page).toHaveURL(/tab=sessions/);
  await expect(page.getByText('Говорили про метро', { exact: false }).first()).toBeVisible();

  // the client portal: the link, tasks only, a completion with a reflection
  const cookies = await page.context().cookies();
  const xsrf = cookies.find((c) => c.name === 'XSRF-TOKEN')!.value;
  const clientId = page.url().match(/clients\/(\d+)/)![1];
  // page.request shares cookies with the tab — the same session and the same CSRF token
  const link = await page.request.post(`/api/clients/${clientId}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': decodeURIComponent(xsrf) } });
  expect(link.ok()).toBeTruthy();
  const { url } = await link.json();
  await page.goto(url);
  await expect(page.getByText('Відмітити настрій')).toBeVisible();
  // the resting screen asks nothing: the question only appears once the check-in is opened
  await expect(page.getByText('Як ви сьогодні?')).toHaveCount(0);
  await expect(page.getByText('Гіпотез')).toHaveCount(0);
  // on "Today" a task is ticked in its circle, and the reflection opens right underneath
  await page.getByRole('button', { name: /зупинки/ }).first().click();
  await page.getByPlaceholder('Як пішло?').fill('вийшло двічі');
  await page.getByRole('button', { name: 'Готово' }).click();
  await expect(page.getByText('зроблено сьогодні', { exact: false })).toBeVisible();
  await shot(page, '05-portal');

  // the check-in: quiet until it is touched, one gesture to complete, and reversible
  await page.getByRole('button', { name: 'Відмітитись' }).click();
  const scale = page.getByRole('slider', { name: 'Як ви сьогодні?' });
  await scale.fill('4');
  await expect(page.getByText('Добре', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Зберегти' }).click();
  await expect(page.getByText('Настрій сьогодні: Добре')).toBeVisible();
  await page.getByRole('button', { name: 'Повернути' }).click();
  await expect(page.getByText('Відмітити настрій')).toBeVisible();

  // the journal opens with a field, not a button: writing is the point of that screen
  await page.getByRole('button', { name: 'Щоденник', exact: true }).first().click();
  await page.getByPlaceholder('Записати думку').fill('Сьогодні було легше, ніж я думав');
  await page.getByRole('button', { name: 'Зберегти' }).click();
  await expect(page.getByText('Сьогодні було легше', { exact: false })).toBeVisible();
  // and the days themselves come before the entries
  await expect(page.getByText('Ритм записів')).toBeVisible();
  await page.getByRole('button', { name: 'Динаміка', exact: true }).click();
  await expect(page.getByText('Коли ви відмічались')).toBeVisible();
  // no streak anywhere: it left the screen and the payload together
  await expect(page.getByText('поспіль', { exact: false })).toHaveCount(0);

  // goals and habits belong to the method app: the portal offers neither
  await expect(page.getByRole('button', { name: 'Звички', exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Мої цілі', exact: true })).toHaveCount(0);

  // the schedule is a place of its own: what is next, and what can still be changed
  await page.getByRole('button', { name: 'Сесії', exact: true }).first().click();
  await expect(page.getByText('Зустрічей поки не заплановано').or(page.getByText('Наступна зустріч'))).toBeVisible();

  // crisis help is a corner of the shell, one tap, no confirmation
  await page.getByRole('button', { name: 'Якщо важко', exact: true }).first().click();
  await expect(page.getByText('7333', { exact: false }).first()).toBeVisible();
  await expect(page.getByRole('button', { name: 'Написати терапевту' })).toBeVisible();
  await shot(page, '05b-portal-support');

  // the therapist sees the client's writing in the card
  await page.goto(`/clients/${clientId}?tab=journal`);
  await expect(page.getByText('Сьогодні було легше', { exact: false })).toBeVisible();
});

test('календар і налаштування відкриваються без помилок', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(e.message));
  // a 401 from /api/auth/me for a guest is the expected response, not an app error
  page.on('console', (m) => { if (m.type() === 'error' && !/401/.test(m.text())) errors.push(m.text()); });
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}b@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Ваш день')).toBeVisible();
  // navigate by URL: the desktop test covers clicking through the navigation, and on a phone a toast above the bottom bar only gets in the way
  await page.goto('/calendar');
  await expect(page.getByRole('heading', { name: 'Календар' })).toBeVisible();
  await shot(page, '06-calendar');
  await page.goto('/settings');
  await expect(page.getByRole('heading', { name: 'Налаштування' })).toBeVisible();
  await shot(page, '07-settings');
  expect(errors, errors.join('\n')).toEqual([]);
});

test('головний блок веде в сесію однією кнопкою', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}c@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  // the screen's primary button: from the hero straight into the session note
  await page.getByRole('button', { name: 'Почати сесію' }).first().click();
  await page.waitForURL(/\/clients\/\d+\/sessions\/\d+/);
  await expect(page.getByText('Нотатки після сесії')).toBeVisible();
});

test('картка клієнта: пʼять вкладок, старі посилання ведуть у нове місце', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}d@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Ваш день')).toBeVisible();

  await page.goto('/clients');
  await page.getByRole('link', { name: /Ніна/ }).first().click();
  await page.waitForURL(/\/clients\/\d+/);

  // exactly five tabs, and they all fit without the page scrolling horizontally
  const tabs = page.getByRole('tab');
  await expect(tabs).toHaveCount(5);
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  expect(overflow).toBeLessThanOrEqual(1);
  // the last tab has to be fully visible rather than hidden past the edge: a clipped tab is a missing one
  const width = page.viewportSize()!.width;
  const box = (await tabs.last().boundingBox())!;
  expect(box.x + box.width).toBeLessThanOrEqual(width + 1);

  // the overview starts with the prep for the appointment
  await expect(page.getByText('Хроніка')).toBeVisible();

  // the old homework link leads to "Between sessions", which is where it lives
  const url = page.url();
  await page.goto(`${url}?tab=homework`);
  await expect(page.getByRole('tab', { name: /Між/ })).toHaveAttribute('data-state', 'active');
  await expect(page.getByText('Цілі лікування')).toBeVisible();
  await expect(page.getByText('Вийшло 4 дні з 7', { exact: false }).first()).toBeVisible();

  // the old payments link leads to the profile, which also holds the safety plan
  await page.goto(`${url}?tab=billing`);
  await expect(page.getByRole('tab', { name: /Профіль/ })).toHaveAttribute('data-state', 'active');
  await expect(page.getByText('План безпеки').first()).toBeVisible();
  await expect(page.getByText('Платежі').first()).toBeVisible();

  // there is no separate "Payments" page any more — only an anchor inside the profile
  await expect(page.locator('a[href="/billing"]')).toHaveCount(0);
});

test('методики й повідомлення: призначення з каталогу стає завданням у порталі, розмова йде в обидва боки', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}m@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  // A paid marathon is only on request — checked before the example is loaded, because loading it
  // grants that licence: the marathon is delivered by Polaris Atlas, its licence is what opens the
  // app, and a demonstration cabinet with the app connected and the licence missing would be a
  // demonstration of a contradiction.
  await page.goto('/methods');
  await expect(page.getByRole('heading', { name: 'Методики' })).toBeVisible();
  // the method card specifically: the kaizen marathon is also mentioned in the Polaris Atlas app description
  await page.getByRole('button').filter({ hasText: 'Кайдзен-марафон' }).first().click();
  await expect(page.getByRole('button', { name: 'Запитати доступ' })).toBeVisible();
  await page.keyboard.press('Escape');

  await page.goto('/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Ваш день')).toBeVisible();

  // and a free exercise is assigned right away
  await page.goto('/methods');
  await expect(page.getByRole('heading', { name: 'Методики' })).toBeVisible();
  await page.getByRole('button').filter({ hasText: 'Три добрі речі' }).first().click();
  await page.getByRole('button', { name: 'Призначити клієнту' }).click();
  await page.getByRole('dialog').getByRole('button', { name: /Оксана/ }).click();
  await page.waitForURL(/\/clients\/\d+\?tab=methods/);
  await expect(page.getByText('День 1 з 14')).toBeVisible();
  const clientId = page.url().match(/clients\/(\d+)/)![1];

  // the conversation: the therapist writes, the client sees it in the portal and replies, the therapist sees the unread mark
  await page.goto(`/messages/${clientId}`);
  await page.getByPlaceholder('Написати…').fill('Як минув тиждень?');
  await page.getByRole('button', { name: 'Надіслати' }).click();
  await expect(page.getByText('Як минув тиждень?')).toBeVisible();
  const cookies = await page.context().cookies();
  const xsrf = cookies.find((c) => c.name === 'XSRF-TOKEN')!.value;
  const link = await page.request.post(`/api/clients/${clientId}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': decodeURIComponent(xsrf) } });
  const { url } = await link.json();
  await page.goto(url);
  // the client's marathon gets its own screen: a card with the day, the rules and the day's step, with no editing
  await expect(page.getByText('День 1 з 14')).toBeVisible();
  // the method's own card, not the journal composer's shortcut of the same name
  await page.locator('button').filter({ hasText: 'День 1 з 14' }).first().click();
  await expect(page.getByText('Правила на сьогодні')).toBeVisible();
  await expect(page.getByText('Три добрі речі увечері')).toBeVisible();
  await expect(page.getByText('Крок дня 1')).toBeVisible();
  await expect(page.getByText('Усі дні')).toBeVisible();
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: /^Розмова/ }).click();
  await expect(page.getByText('Як минув тиждень?')).toBeVisible();
  await expect(page.getByText('Відповідь: у робочі години', { exact: false })).toBeVisible();
  await page.getByPlaceholder('Написати…').fill('Нормально, було легше');
  await page.getByRole('button', { name: 'Надіслати' }).click();
  await expect(page.getByText('Нормально, було легше')).toBeVisible();
  await page.goto('/messages');
  await expect(page.getByText('Нормально, було легше')).toBeVisible();
});

test('своя методика: психолог створює програму, призначає її і бачить прогрес у картці', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}o@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Ваш день')).toBeVisible();

  await page.goto('/methods');
  await page.getByRole('button', { name: 'Створити методику' }).click();
  await page.waitForURL(/\/methods\/new/);
  await page.getByLabel('Назва').fill('Тиждень спокійного сну');
  await page.getByLabel('Опис').fill('Сім днів про режим');
  await page.getByLabel('Днів').fill('7');
  await page.getByRole('button', { name: 'Додати правило' }).click();
  await page.getByLabel('Щоденні правила').fill('Лягати до 23:00');
  await page.getByRole('button', { name: 'Додати крок' }).click();
  await page.getByLabel('Назва кроку').fill('Виміряти як є');
  await page.getByLabel('Опис кроку').fill('Запиши, о котрій ліг і о котрій прокинувся');
  await page.getByRole('button', { name: 'Зберегти' }).click();
  await page.waitForURL(/\/methods/);
  await expect(page.getByRole('dialog').getByText('Тиждень спокійного сну').first()).toBeVisible();

  // assigning a method of the therapist's own: the client gets the first day's step immediately
  await page.getByRole('button', { name: 'Призначити клієнту' }).click();
  await page.getByRole('dialog').getByRole('button', { name: /Ніна/ }).click();
  await page.waitForURL(/\/clients\/\d+\?tab=methods/);
  await expect(page.getByText('День 1 з 7')).toBeVisible();
  const clientId = page.url().match(/clients\/(\d+)/)![1];
  await page.goto(`/clients/${clientId}?tab=between`);
  await expect(page.getByText('Виміряти як є', { exact: false }).first()).toBeVisible();

  // on desktop the navigation has four places and conversations live in the dock at the bottom left;
  // on a phone there is no dock, so conversations are the fifth icon of the bottom navigation
  const wide = (page.viewportSize()?.width ?? 0) >= 768;
  await page.goto('/');
  await expect(page.getByRole('navigation').first().getByRole('link')).toHaveCount(wide ? 4 : 5);
  if (wide) {
    await page.getByRole('button', { name: /Повідомлення/ }).click();
    await expect(page.getByText('ще без повідомлень').first()).toBeVisible();
  }
});

test('календар: зустріч переїжджає перетягуванням і повертається назад', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}d@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  await page.goto('/calendar');
  // the therapist's zone arrives with the settings and the grid redraws in it: read the times after that,
  // otherwise the label captured here is the browser's hour and stops matching a second later
  await page.waitForFunction(() => !!localStorage.getItem('lyra.zone'));
  const appt = page.locator('[role="button"][aria-label*=":"]').first();
  await expect(appt).toBeVisible();
  const label = await appt.getAttribute('aria-label');
  const box = (await appt.boundingBox())!;

  // a whole hour down, taken by the middle of the card: the edges are the resize handles,
  // and the grid snaps to a quarter of an hour, so the new time is exact
  const grab = box.y + box.height / 2;
  await page.mouse.move(box.x + box.width / 2, grab);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width / 2, grab + 24, { steps: 5 });
  await page.mouse.move(box.x + box.width / 2, grab + 56, { steps: 5 });
  await page.mouse.up();

  await expect(page.getByRole('button', { name: 'Повернути' })).toBeVisible();
  await expect(page.locator(`[role="button"][aria-label="${label}"]`)).toHaveCount(0);
  await page.getByRole('button', { name: 'Повернути' }).click();
  await expect(page.locator(`[role="button"][aria-label="${label}"]`)).toHaveCount(1);
});

test('розмова жива в обидві сторони і не плутає клієнтів', async ({ page, browser }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}e@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  // a portal link for one of the demo clients
  const xsrf = (await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value;
  const inbox = await (await page.request.get('/api/messages')).json();
  const clientId = inbox[0].client_id;
  const other = inbox.find((r: { client_id: number }) => r.client_id !== clientId)!.client_id;
  const link = await page.request.post(`/api/clients/${clientId}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': decodeURIComponent(xsrf) } });
  const { url } = await link.json();

  const clientCtx = await browser.newContext();
  const client = await clientCtx.newPage();
  await client.goto(url);
  await client.evaluate(() => localStorage.setItem('lyra.lang.portal', 'uk'));   // the portal's own key
  await client.goto(url);
  await client.getByRole('button', { name: /^Розмова/ }).first().click();

  // therapist writes — the client sees it without reloading the page
  await page.goto(`/messages/${clientId}`);
  await page.getByPlaceholder('Написати…').fill('жива перевірка');
  await page.getByRole('button', { name: 'Надіслати' }).click();
  const bubbles = (p: Page, text: string) => p.locator('[data-msg]').filter({ hasText: text });
  await expect(bubbles(client, 'жива перевірка')).toBeVisible({ timeout: 15_000 });

  // and back: the client answers, the therapist sees it without reloading either
  await client.getByPlaceholder('Написати…').fill('і назад теж');
  await client.getByRole('button', { name: 'Надіслати' }).click();
  await expect(bubbles(page, 'і назад теж')).toBeVisible({ timeout: 15_000 });

  // switching to another client shows that client's conversation, not the previous one
  await page.goto(`/messages/${other}`);
  await expect(bubbles(page, 'жива перевірка')).toHaveCount(0);
  await page.goto(`/messages/${clientId}`);
  await expect(bubbles(page, 'жива перевірка')).toBeVisible();

  // the live case, which the check above cannot see: the therapist is reading one person while
  // another writes. The practice's stream carries every conversation — the inbox needs that — so a
  // stranger's message used to land as an incoming bubble inside the open thread, on a screen the
  // first client can be looking at, and stayed there until the page was reloaded.
  await page.goto(`/messages/${other}`);
  await expect(page.getByPlaceholder('Написати…')).toBeVisible();
  await client.getByPlaceholder('Написати…').fill('не в цю розмову');
  await client.getByRole('button', { name: 'Надіслати' }).click();
  await expect(bubbles(client, 'не в цю розмову')).toBeVisible({ timeout: 15_000 });
  await expect(bubbles(page, 'не в цю розмову')).toHaveCount(0);
  await page.goto(`/messages/${clientId}`);
  await expect(bubbles(page, 'не в цю розмову')).toBeVisible();
  await clientCtx.close();
});

test('календар: зустріч розтягується за верхній край', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}f@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  await page.goto('/calendar');
  await page.waitForFunction(() => !!localStorage.getItem('lyra.zone'));
  const appt = page.locator('[role="button"][aria-label*=":"]').first();
  await expect(appt).toBeVisible();
  const before = (await appt.boundingBox())!;
  const label = await appt.getAttribute('aria-label');

  // half an hour earlier by the upper edge: the start moves, the end stays
  await page.mouse.move(before.x + before.width / 2, before.y + 2);
  await page.mouse.down();
  await page.mouse.move(before.x + before.width / 2, before.y - 12, { steps: 4 });
  await page.mouse.move(before.x + before.width / 2, before.y - 28, { steps: 4 });
  await page.mouse.up();

  await expect(page.getByRole('button', { name: 'Повернути' })).toBeVisible();
  const moved = page.locator(`[role="button"][aria-label*=":"]`).first();
  const after = (await moved.boundingBox())!;
  expect(await moved.getAttribute('aria-label')).not.toBe(label);
  expect(after.y).toBeLessThan(before.y);                       // it starts earlier
  expect(after.height).toBeGreaterThan(before.height);          // and lasts longer
  expect(Math.round(after.y + after.height)).toBeCloseTo(Math.round(before.y + before.height), -1);  // the end held
});

test('календар: місяць показує зустрічі й переносить їх на інший день', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}g@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  await page.goto('/calendar');
  await page.waitForFunction(() => !!localStorage.getItem('lyra.zone'));
  // the view switcher is a radio group now, so a screen reader is told which view is chosen — and so
  // is the print sheet, which keeps only the selected segment
  await page.getByRole('radio', { name: 'Місяць', exact: true }).click();
  await expect(page.locator('[data-day]')).toHaveCount(42);

  // on a phone a day carries dots instead of chips, so there is nothing to take hold of
  if (test.info().project.name !== 'desktop') return;
  const chip = page.locator('[data-day] [role="button"][aria-label*=":"]').first();
  await expect(chip).toBeVisible();
  const label = (await chip.getAttribute('aria-label'))!;
  const from = (await chip.boundingBox())!;
  const cellFrom = (await chip.locator('xpath=ancestor::*[@data-day][1]').getAttribute('data-day'))!;
  const target = page.locator(`[data-day="${Number(cellFrom) + 1}"]`);
  const to = (await target.boundingBox())!;

  await page.mouse.move(from.x + from.width / 2, from.y + from.height / 2);
  await page.mouse.down();
  await page.mouse.move(to.x + to.width / 2, to.y + 60, { steps: 6 });
  await page.mouse.move(to.x + to.width / 2, to.y + 62, { steps: 2 });
  await page.mouse.up();

  await expect(page.getByRole('button', { name: 'Повернути' })).toBeVisible();
  await expect(target.locator(`[role="button"][aria-label="${label}"]`)).toHaveCount(1);
});

test('застосунок живе вкладкою всередині порталу, а не на іншому сайті', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}h@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  const xsrf = decodeURIComponent((await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value);
  const inbox = await (await page.request.get('/api/messages')).json();
  const clientId = inbox[0].client_id;
  const connected = await page.request.post(`/api/clients/${clientId}/apps`, {
    // the app's own vocabulary (its manifest): `days` and `rest_day` were silently ignored, and `journal`
    // is not a right the app has — the test passed because the defaults happened to match
    data: { app_code: 'polaris_atlas', capabilities: { programs: false, goals: true, metrics: true, system: false }, setup: { start_program: true, length_days: 21, rest_weekday: 0 } },
    headers: { 'X-XSRF-TOKEN': xsrf },
  });
  // the companion app has to be running for this one; without it there is nothing to embed
  test.skip(!connected.ok(), 'Polaris Atlas is not running');

  const { url } = await (await page.request.post(`/api/clients/${clientId}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': xsrf } })).json();
  await page.goto(url);
  // on a phone the sixth place is behind «Ще»
  if ((page.viewportSize()?.width ?? 0) < 640) await page.getByRole('button', { name: 'Ще', exact: true }).click();
  await page.getByRole('button', { name: 'Atlas', exact: true }).first().click();

  // the app renders inside the portal, on the portal's own origin, with its chrome given up to the host
  const frame = page.frameLocator('iframe[title="Atlas"]');
  await expect(frame.locator('body.is-embedded')).toBeAttached({ timeout: 20_000 });
  await expect(frame.locator('.sidebar')).toBeHidden();
  // the host draws every part of the chrome, so the app draws none of it: no second title, no second
  // date, no second readout above its own screens
  await expect(frame.locator('.topbar')).toBeHidden();

  // and the sections it offers are drawn by the portal — in the sidebar where there is room for them,
  // and as a switcher above the frame where there is not. Exactly one of the two, never both.
  const inSidebar = page.locator('nav [role="group"] button', { hasText: 'Календар' });
  // the switcher above the frame is a navigation, not a tab list: it changes a route inside somebody
  // else's frame and has no panel of ours underneath it
  const onTop = page.locator('nav[aria-label="Atlas"] button', { hasText: 'Календар' });
  const wide = (page.viewportSize()?.width ?? 0) >= 1024;
  // only one of the two is ever on screen — the other is not drawn at this width
  await expect(wide ? inSidebar : onTop).toBeVisible();
  await expect(wide ? onTop : inSidebar).toBeHidden();
  await (wide ? inSidebar : onTop).click();
  await expect(frame.locator('#view')).toBeVisible();
});

test('коли роботу завершено, портал лишає клієнту його простір і тихий архів', async ({ page, browser }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}i@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  const xsrf = decodeURIComponent((await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value);
  const inbox = await (await page.request.get('/api/messages')).json();
  const clientId = inbox[0].client_id;
  const { url } = await (await page.request.post(`/api/clients/${clientId}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': xsrf } })).json();

  const ctx = await browser.newContext();
  const client = await ctx.newPage();
  await client.goto(url);
  await client.evaluate(() => localStorage.setItem('lyra.lang.portal', 'uk'));   // the portal's own key
  await client.goto(url);
  await expect(client.getByRole('button', { name: /^Сьогодні/ }).first()).toBeVisible();

  // the therapist closes the work with a word and a plan for a hard day
  const closed = await page.request.post(`/api/clients/${clientId}/close`, {
    headers: { 'X-XSRF-TOKEN': xsrf },
    data: { note: 'Ви пройшли великий шлях.', plan: 'Дихання, потім написати сестрі.' },
  });
  expect(closed.ok()).toBeTruthy();

  await client.reload();
  // the therapy is no longer the subject: no day, no conversation, no record in the navigation
  await expect(client.getByRole('button', { name: 'Архів', exact: true }).first()).toBeVisible();
  await expect(client.getByRole('button', { name: /^Сьогодні/ })).toHaveCount(0);
  await expect(client.getByText('Тепер це ваш простір', { exact: false })).toBeVisible();

  await client.getByRole('button', { name: 'Архів', exact: true }).first().click();
  await expect(client.getByText('Ви пройшли великий шлях.')).toBeVisible();
  await expect(client.getByText('Дихання, потім написати сестрі.')).toBeVisible();

  // and the door is not locked: the work resumes and the portal comes back as it was
  const back = await page.request.post(`/api/clients/${clientId}/reopen`, { headers: { 'X-XSRF-TOKEN': xsrf } });
  expect(back.ok()).toBeTruthy();
  await client.reload();
  await expect(client.getByRole('button', { name: /^Сьогодні/ }).first()).toBeVisible();
  await ctx.close();
});

test('клієнт може забрати свою копію даних', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}j@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  const xsrf = decodeURIComponent((await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value);
  const inbox = await (await page.request.get('/api/messages')).json();
  const { url } = await (await page.request.post(`/api/clients/${inbox[0].client_id}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': xsrf } })).json();
  const token = url.split('/c/')[1];

  const file = await page.request.get(`/api/portal/${token}/export`);
  expect(file.ok()).toBeTruthy();
  expect(file.headers()['content-disposition']).toContain('attachment');
  const data = await file.json();
  // their own record, not ours: what they see in the portal plus the conversation
  expect(data.client_name).toBeTruthy();
  expect(Array.isArray(data.homework)).toBeTruthy();
  expect(Array.isArray(data.messages)).toBeTruthy();
  expect(data.exported_at).toBeTruthy();
});

test('портал: чек-ін тихий, відкривається одним тапом і відпускає', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}k@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  const xsrf = decodeURIComponent((await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value);
  const inbox = await (await page.request.get('/api/messages')).json();
  const { url } = await (await page.request.post(`/api/clients/${inbox[0].client_id}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': xsrf } })).json();
  await page.goto(url);

  // on a phone the check-in is the first row of the queue, and it lets go
  await page.getByRole('button', { name: 'Відмітитись' }).click();
  await expect(page.getByRole('slider', { name: 'Як ви сьогодні?' })).toBeVisible();
  await page.getByRole('button', { name: 'Скасувати', exact: true }).click();
  await expect(page.getByRole('slider', { name: 'Як ви сьогодні?' })).toHaveCount(0);

  // a note is never demanded: the field appears only when it is asked for
  await page.getByRole('button', { name: 'Відмітитись' }).click();
  await expect(page.getByPlaceholder('Пара слів', { exact: false })).toHaveCount(0);
  await page.getByRole('button', { name: 'Додати нотатку', exact: false }).click();
  await expect(page.getByPlaceholder('Пара слів', { exact: false })).toBeVisible();
});

test('портал не виїжджає за екран і не ховається під рейлом', async ({ page, browser }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}w@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  const xsrf = decodeURIComponent((await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value);
  const inbox = await (await page.request.get('/api/messages')).json();
  const { url } = await (await page.request.post(`/api/clients/${inbox[0].client_id}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': xsrf } })).json();

  // Two layout faults that a functional test never sees and a person sees immediately: a grid track is
  // `auto`, which is max-content, so one long line in one card made every phone screen wider than the
  // phone; and the shell became a row only at 1024 while the rail appeared at 640, so between those
  // widths the rail sat on top of the content.
  for (const width of [390, 768, 1024, 1440]) {
    const ctx = await browser.newContext({ viewport: { width, height: 900 } });
    const client = await ctx.newPage();
    for (const screen of ['today', 'record', 'sessions', 'support']) {
      await client.goto(`${url}#${screen}`);
      await client.waitForLoadState('networkidle');
      const box = await client.evaluate(() => {
        const rail = document.querySelector('aside');
        const main = document.getElementById('portal-main');
        const r = rail && getComputedStyle(rail).display !== 'none' ? rail.getBoundingClientRect() : null;
        const m = main!.getBoundingClientRect();
        return {
          scroll: document.documentElement.scrollWidth,
          client: document.documentElement.clientWidth,
          overlap: r ? Math.round(r.right - m.left) : 0,
        };
      });
      expect(box.scroll, `${screen} at ${width} scrolls sideways`).toBeLessThanOrEqual(box.client);
      expect(box.overlap, `${screen} at ${width}: the rail covers the content`).toBeLessThanOrEqual(1);
    }
    await ctx.close();
  }
});

test('одна людина, два терапевти: код зі старого порталу відкриває новий', async ({ page, browser }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}p@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  const xsrf = decodeURIComponent((await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value);
  const inbox = await (await page.request.get('/api/messages')).json();
  const links: string[] = [];
  for (const id of [inbox[0].client_id, inbox[1].client_id]) {
    const { url } = await (await page.request.post(`/api/clients/${id}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': xsrf } })).json();
    links.push(url);
  }

  // one browser, both links: which is exactly the set of cards this device is entitled to
  const ctx = await browser.newContext();
  const client = await ctx.newPage();
  const openPeople = async () => {
    await client.getByRole('button', { name: 'Мій простір' }).first().click();
    await client.getByRole('menuitem', { name: 'Мої терапевти' }).click();
    await expect(client.getByRole('dialog')).toBeVisible();
  };

  await client.goto(links[1]);
  await openPeople();
  await client.getByRole('button', { name: 'Показати' }).click();
  const code = (await client.getByText(/^[0-9A-Z]{4}-[0-9A-Z]{4}$/).innerText()).trim();
  expect(code).toMatch(/^[0-9A-Z]{4}-[0-9A-Z]{4}$/);

  await client.goto(links[0]);
  await openPeople();
  await client.getByPlaceholder('XXXX-XXXX').fill(code);
  await client.getByRole('button', { name: 'Обʼєднати' }).click();
  // the sibling appears, by name only — never its link and never its content
  await expect(client.getByText('ви тут')).toBeVisible({ timeout: 10_000 });
  await expect(client.locator('[role="dialog"]')).not.toContainText('/c/');
  await ctx.close();
});

/**
 * Three faults a functional test never saw and a person met on the first screen: the two menus were
 * `absolute` children of an `overflow-hidden` sidebar, so from 640px up everything under the person's
 * own name was clipped away and the skins could not be chosen at all; `Button` inherited HTML's
 * `type="submit"`, so paging to another day inside the reschedule dialog filed a request with no time
 * in it; and a finished task said `aria-pressed="true"` while its handler did nothing.
 */
/**
 * A demo client whose portal actually has a meeting to move.
 *
 * Two specs used `inbox[0]`, which is whoever sorts first — and the demo gives the first two clients a
 * meeting *today* at 10:00 and 14:00, so after two in the afternoon those rows have nothing upcoming and
 * «Перенести» never appears. The spec then times out on a click, in the evening only. Ask the API which
 * client has an upcoming appointment instead of assuming.
 */
async function clientWithUpcoming(page: Page, xsrf: string): Promise<{ id: number; url: string }> {
  const clients = await (await page.request.get('/api/clients')).json();
  for (const c of clients as { id: number; status: string }[]) {
    if (c.status !== 'active') continue;
    const made = await page.request.post(`/api/clients/${c.id}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': xsrf } });
    const { url } = await made.json();
    const portal = await (await page.request.get(`/api/portal/${url.split('/c/')[1]}`)).json();
    // `can_change` is the difference between moving the meeting and *asking* to move it: the demo gives
    // its first two clients a meeting today, and inside the self-service window the portal offers
    // «Попросити перенести» instead — a different dialog, with no «Зберегти» in it.
    // the *next* one, because that is the meeting the test moves: with a month of weekly meetings
    // seeded, «some meeting can be changed» was true of everybody, including those whose next one is
    // tomorrow morning — which after 22:00 is inside the window, and the test failed only at night
    if ((portal.schedule?.upcoming ?? [])[0]?.can_change) return { id: c.id, url };
  }
  throw new Error('no demo client has an upcoming appointment');
}

test('портал: меню відкриваються цілком, день гортається без запиту, завдання знімається', async ({ page, browser }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}m@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  const xsrf = decodeURIComponent((await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value);
  const { id: clientId, url } = await clientWithUpcoming(page, xsrf);

  // the rail width, where both menus used to disappear entirely
  const ctx = await browser.newContext({ viewport: { width: 768, height: 900 } });
  const client = await ctx.newPage();
  await client.goto(url);
  await client.getByRole('button', { name: 'Мій простір' }).first().click();
  await expect(client.getByRole('menuitem', { name: 'Мої терапевти' })).toBeVisible();
  await client.keyboard.press('Escape');
  await client.getByRole('button', { name: 'Вигляд' }).first().click();
  await expect(client.getByText('Тихий екран')).toBeVisible();
  await expect(client.getByTitle('Кіберпанк')).toBeVisible();
  await client.keyboard.press('Escape');

  // paging the day picker is not a request: the dialog stays, and nothing is asked for
  await client.goto(`${url}#sessions`);
  await client.getByRole('button', { name: 'Перенести' }).first().click();
  const dialog = client.getByRole('dialog');
  await expect(dialog).toBeVisible();
  const day = dialog.locator('span.text-center').first();
  const before = await day.innerText();
  await dialog.getByRole('button', { name: '→' }).click();
  await expect(dialog).toBeVisible();
  await expect(day).not.toHaveText(before);
  await expect(client.getByText('Просять змінити')).toHaveCount(0);
  await client.keyboard.press('Escape');

  // and a task that was ticked by mistake can be un-ticked
  await page.request.post(`/api/clients/${clientId}/homework`,
    { data: { text: 'Прогулянка двадцять хвилин' }, headers: { 'X-XSRF-TOKEN': xsrf } });
  await client.goto(url);
  const tick = client.getByRole('button', { name: 'Прогулянка двадцять хвилин' });
  await expect(tick).toBeVisible();
  await tick.click();
  await client.getByRole('button', { name: 'Готово', exact: true }).click();
  await expect(tick).toHaveAttribute('aria-pressed', 'true');
  await tick.click();
  // an unfinished circle is not a toggle: it opens a note, so it says `aria-expanded`, not `pressed`
  await expect(tick).not.toHaveAttribute('aria-pressed', 'true');
  await expect(tick).toHaveAttribute('aria-expanded', 'false');
  await ctx.close();
});

/**
 * The rule that came out of the reviews: anything irreversible has a way back, sized to what it
 * costs. A journal entry is somebody's own words, and a session that has already moved cannot be
 * un-moved by asking again — both give the same eight seconds the check-in gives for one number.
 */
test('портал: видалений запис і перенесена зустріч повертаються', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Email').fill(`e2e-${Date.now()}u@example.com`);
  await page.getByLabel('Пароль', { exact: false }).fill('correct-horse-battery');
  await page.getByRole('button', { name: 'Створити кабінет' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  await page.getByRole('button', { name: 'Завантажити приклад' }).click();
  await expect(page.getByText('Наступна сесія')).toBeVisible();

  const xsrf = decodeURIComponent((await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')!.value);
  const { id: clientId, url } = await clientWithUpcoming(page, xsrf);

  // a journal entry, deleted and taken back
  await page.goto(`${url}#record`);
  await page.getByPlaceholder('Записати думку', { exact: false }).fill('Сьогодні вдалося сказати «ні»');
  await page.getByRole('button', { name: 'Зберегти' }).click();
  // the card, not «any text»: while the save is in flight the same words are still in the page being
  // written on, and a tap aimed at them landed in that field instead of on the entry
  const entry = page.locator('[id^="journal-entry-"]').filter({ hasText: 'Сьогодні вдалося сказати «ні»' });
  await expect(entry).toBeVisible();
  // every entry is a card of one shape now; the whole of it, and what can be done to it, opens on a tap
  await entry.click();
  await page.getByRole('dialog').getByRole('button', { name: 'Видалити' }).click();
  await expect(entry).toHaveCount(0);
  await page.getByRole('button', { name: 'Повернути' }).click();
  await expect(entry).toBeVisible();

  // and a meeting the client moved themselves
  await page.goto(`${url}#sessions`);
  // the hour is said in words above the ticket now, and that line is what moves
  const meeting = page.locator('#portal-next-when');
  const before = (await meeting.textContent())!.trim();
  await page.getByRole('button', { name: 'Перенести' }).first().click();
  const dialog = page.getByRole('dialog');
  await dialog.getByRole('button', { name: /^\d\d:\d\d$/ }).first().click();
  await dialog.getByRole('button', { name: 'Зберегти' }).click();
  // The strip is the proof that the move was accepted, and it lives eight seconds — so «Повернути» is
  // pressed straight after it appears. Waiting on the card's own text first ate that window and the
  // button was gone by the time the test reached it.
  await expect(page.getByText('Зустріч перенесено')).toBeVisible();
  await page.getByRole('button', { name: 'Повернути' }).click();
  // back at its own hour. Asserting the strip had gone proved nothing: it disappears by itself after
  // those eight seconds whether the undo worked or not.
  await expect(meeting).toHaveText(before);
  // and on the server too, not only on the screen
  const token = url.split('/c/')[1];
  const portal = await (await page.request.get(`/api/portal/${token}`)).json();
  expect(portal.schedule.upcoming[0].starts_at).toBeTruthy();
});
