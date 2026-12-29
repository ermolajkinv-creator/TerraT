# TerraT · Лента и плеер / Feed and player

## Русский

По умолчанию функции выключены. Включай их по одной. Для проверки фильтров перейди к новой подборке рекомендаций. Изменения касаются процесса приложения на этом устройстве.

| Настройка | Как работает | Ограничения |
| --- | --- | --- |
| Реклама и LIVE | В копии списка рекомендаций пропускаются записи с признаками рекламы или эфира. На экране скрываются узнаваемые промобаннеры. | Формат списка и признаки зависят от сборки. Нативная реклама внутри видео остаётся. |
| Слова и хештеги | Проверяется вхождение подстроки в описание без учёта регистра. Разделители — запятая и новая строка. Учитываются первые 500 уникальных записей. | Символ # входит в подстроку. «кот» совпадёт и с «котёнок». |
| Перемотка и скорость | Для распознанного видеоплеера выводится дополнительная полоса. Удержание временно задаёт 2×, отпускание возвращает выбранную скорость. | Нужны доступные методы позиции, длительности и перемотки или изменения скорости. Для эфиров и некоторых проигрывателей эти методы недоступны. |
| Автопрокрутка | При переходе через конец ролика запрашивается следующая страница видимого вертикального пейджера. | Завершение определяется по позиции примерно четыре раза в секунду. Очень короткие ролики, перемотка и смена движка могут дать пропуск или ложное срабатывание. Отдельная служба специальных возможностей не требуется. |
| Чистый экран | Скрывает распознанные подписи, кнопки реакции и аватар. «Показать интерфейс» отключает режим. | Если нужные элементы отрисованы вместе с видео или переименованы, они могут остаться видимыми. |
| Чёрный фон TikTok | Меняет тёмно-серые однотонные фоны в распознанных комментариях, профиле, настройках и сообщениях. | Градиенты, картинки, поверхности без доступных View и собственная отрисовка не меняются. |
| Копирование текста | Удержание распознанного описания или текста комментария копирует его в системный буфер обмена. | Штатное меню приложения также может открыться. Поля ввода игнорируются. |

**Диагностика.** В журнале TerraT строка `Feed: … list methods, … playback methods` показывает найденные методы. Ноль методов списка означает, что фильтры модели не подключены. Даже при ненулевом значении конкретный экран может использовать другой класс. Отключи проблемную функцию и открой экран заново. В журнале укажи версию приложения при сообщении об ошибке.

## English

All features default to off. Enable them individually. Load fresh recommendations to check the filters. The changes affect the local app process.

| Setting | Behaviour | Limitations |
| --- | --- | --- |
| Ads and LIVE | Filters flagged posts from a copy of the returned list. Hides recognised promotional banners. | Model names and flags vary across builds. Promotions embedded in a video remain visible. |
| Keywords | Checks captions for case-insensitive substrings. Separate entries with commas or newlines. The first 500 unique entries are used. | Hash signs are literal. A partial word can match a longer word. |
| Seek and speed | Adds a timeline for a recognised video player. Holding temporarily selects 2×. Release restores the chosen speed. | Requires usable player APIs for position, duration, seeking or speed. Support varies across engines. |
| Auto-scroll | Requests the next page from a visible vertical feed pager at an observed end or loop. | Polls position about four times per second. Short clips, rewinds and player changes can cause misses or false positives. No accessibility service is needed. |
| Clear screen | Hides recognised captions, reactions and avatars. Use the restore button to turn the feature off. | Renamed or composited elements can remain visible. |
| Black backgrounds | Replaces solid dark-grey backgrounds in recognised comments, profiles, settings and messages. | Gradients, images, custom rendering and surfaces without accessible views are unchanged. |
| Copy text | Long-press a recognised caption or comment to copy it to the system clipboard. | The host's own menu may open too. Editable fields are ignored. |

**Diagnostics.** TerraT's log reports `Feed: … list methods, … playback methods`. Zero list methods means the model filters are unavailable. A nonzero count does not guarantee that the current screen uses one of those methods. Disable a problematic option, reopen the screen and include the app version with any bug report.
