extends Node
## Игровое состояние: деньги, слоты, заказы, доставка, HUD-данные.

signal money_changed(value: float)
signal job_changed(job: Dictionary)
signal message(text: String)

const SAVE_PATH := "user://cbs_save.json"
const POINTS := [
	Vector2(0, 90), Vector2(1600, 0), Vector2(0, -2400), Vector2(-3200, 0),
	Vector2(2400, 1600), Vector2(-1600, -2400), Vector2(4000, -800),
	Vector2(-2400, 3200), Vector2(800, 4800), Vector2(-4800, -1600),
	Vector2(6400, 2400), Vector2(0, 8000)
]
const DELIVERY_RADIUS := 18.0
const REQUIRED_CARGO := 3
const BASE_PAY := 600.0
const PAY_PER_METER := 4.0

var money := 0.0
var slot := 1
var job_done := false
var dest_idx := 0
var job_time := 0.0
var job_limit := 43.0
var last_payout := 0.0
var cargo_total := 0
var cargo_delivered := 0
var message_timer := 0.0
var message_text := ""

func _ready() -> void:
	load_save()

func reset_job() -> void:
	job_done = false
	job_time = 0.0
	last_payout = 0.0
	cargo_delivered = 0
	dest_idx = (dest_idx + 5) % POINTS.size()
	var d: Vector2 = POINTS[dest_idx]
	job_limit = 25.0 + d.length() / 5.0
	job_changed.emit(current_job())

func current_job() -> Dictionary:
	var d: Vector2 = POINTS[dest_idx]
	return {
		"dest": d, "index": dest_idx, "limit": job_limit,
		"elapsed": job_time, "done": job_done, "payout": last_payout,
		"required": REQUIRED_CARGO
	}

func tick(delta: float) -> void:
	if not job_done:
		job_time += delta
	if message_timer > 0.0:
		message_timer -= delta

func set_message(t: String, dur := 4.0) -> void:
	message_text = t
	message_timer = dur
	message.emit(t)

func add_money(v: float) -> void:
	money = maxf(0.0, money + v)
	money_changed.emit(money)
	save()

## Выплата за доставку: расстояние, число ящиков, состояние, бонус за скорость
func complete_delivery(loaded: int, damage: float, truck_pos: Vector3) -> float:
	var d: Vector2 = POINTS[dest_idx]
	var dist := d.length()
	var frac := minf(float(loaded) / float(REQUIRED_CARGO), 1.0)
	var base := BASE_PAY + dist * PAY_PER_METER
	var fast := job_time <= job_limit
	var payout := base * frac * (1.5 - damage) + (base * 0.5 if fast else 0.0)
	add_money(payout)
	last_payout = payout
	job_done = true
	cargo_delivered = loaded
	set_message("Доставлено! +$%d" % int(payout), 5.0)
	job_changed.emit(current_job())
	return payout

func save() -> void:
	var f := FileAccess.open(SAVE_PATH, FileAccess.WRITE)
	if f:
		f.store_string(JSON.stringify({"slot": slot, "money": money, "dest_idx": dest_idx}))
		f.close()

func load_save() -> void:
	if not FileAccess.file_exists(SAVE_PATH):
		return
	var f := FileAccess.open(SAVE_PATH, FileAccess.READ)
	if f:
		var data = JSON.parse_string(f.get_as_text())
		f.close()
		if data is Dictionary:
			slot = int(data.get("slot", 1))
			money = float(data.get("money", 0.0))
			dest_idx = int(data.get("dest_idx", 0))
