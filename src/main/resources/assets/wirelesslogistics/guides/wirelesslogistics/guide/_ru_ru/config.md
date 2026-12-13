---
navigation:
  title: Настройки сервера
  parent: index.md
  position: 60
---

# Настройки сервера

Владелец сервера задаёт ограничения в файле мира `serverconfig/wirelesslogistics-server.toml` или прямо в игре
через список модов (Моды → Wireless Logistics → Настройки). Игроки видят лимиты в строке состояния редактора.

| Параметр | По умолчанию | |
| --- | --- | --- |
| maxNodes | 128 | Узлов на контроллер |
| maxLinks | 512 | Связей на контроллер |
| maxGraphKiB | 2048 | Самый большой граф, который можно загрузить |
| disabledNodes | нет | Типы узлов, которые нельзя ставить, например `extract_power` |
| maxEditDistance | 64 | С какого расстояния можно редактировать контроллер |
| maxLinkDistance | 64 | Дальность привязанных блоков, 0 — без ограничения |
| permissionCheck | interact | Что владелец должен уметь делать с привязанным блоком: `interact` (открыть), `break` (сломать) или `none` |
| minTickInterval | 5 | Самая быстрая скорость такта (тиков между событиями); за одно событие узел переносит до maxItemsPerOperation |
| maxEventsPerTick | 1024 | Событий на контроллер за игровой тик |
| maxEventDepth | 64 | Самая длинная цепочка событий, защищает от зацикливания |
| maxItemsPerOperation | 1024 | Предметов на узел за событие |
| maxFluidPerOperation | 64000 | Жидкости или химиката (mB) на узел за событие |
| maxEnergyPerOperation | 1000000 | FE на узел за событие |
| maxOpPerOperation | 1000000000 | OP Draconic на узел «Перенос OP» за событие |
