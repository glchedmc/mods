# Debt Calculator 1.0.0 (admin mod)

When a player wrongs you, from a punch up to x-ray, an admin works out from that player's inventory and ender chest what they should hand over to make amends.

- Admins only: server operators (permission level 2 / gamemaster or higher). Open with `/debt` or `/debt <player>`, or from Mod Hub (F8) or Mod Menu.
- Server has Debt Calculator: press **Read from server**. The server checks the sender is an operator, then sends that player's inventory (including armor and offhand) and ender chest. Offline players are read from saved player data.
- Server doesn't have it: use **Manual entry** on the same screen to add items and counts to the inventory list or the ender chest list.
- Pick an offense (Punch, Hit / attack, Kill, Stealing, Griefing, X-ray; add, rename, change values) and press **Calculate**. The mod suggests items whose total worth covers the amends with the smallest overshoot, split into "From inventory" and "From ender chest". If everything is not enough, it says so and shows the shortfall.
- Record debts per player (offense, amount owed, suggested payment, paid/unpaid).
- Item worth table is editable (1 = one diamond).
- It only calculates and lists. It never takes, moves or deletes items.

Server command `/debt lookup <player>` prints the contents in chat (operators only).

Authors: GLCHD, Grok.
