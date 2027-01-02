extends CanvasLayer
## Сенсорное управление: руль (слева), педали (справа), кнопка вида, свайп-камера.
## Использует _gui_input/разметку через Control-ноды, чтобы не мешать свайпу камеры.

signal steer_changed(value: float)
signal throttle_changed(value: float)
signal brake_changed(value: float)
signal view_toggled()

var steer := 0.0
var throttle := 0.0
var brake := 0.0

var _steer_zone: Control
var _steer_knob: ColorRect
var _steer_touch := -1
var _gas_btn: Control
var _brake_btn: Control
var _view_btn: Control
var _gas_touch := -1
var _brake_touch := -1

const COL_STEER := Color(0.11, 0.23, 0.35, 0.85)
const COL_PEDAL := Color(0.14, 0.20, 0.21, 0.85)
const COL_BTN := Color(0.17, 0.19, 0.22, 0.85)
const COL_ACTIVE := Color(0.28, 0.52, 0.78, 0.95)

func _ready() -> void:
	layer = 10
	_build()

func _build() -> void:
	# руль — широкая зона слева внизу
	_steer_zone = _make_zone(COL_STEER)
	_steer_zone.anchor_left = 0.02
	_steer_zone.anchor_right = 0.42
	_steer_zone.anchor_top = 0.72
	_steer_zone.anchor_bottom = 0.98
	add_child(_steer_zone)
	_steer_zone.gui_input.connect(_on_steer_input)

	_steer_knob = ColorRect.new()
	_steer_knob.color = Color(0.95, 0.96, 0.98, 0.95)
	_steer_knob.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_steer_zone.add_child(_steer_knob)

	# педали справа
	_brake_btn = _make_button("ТОРМОЗ", COL_PEDAL)
	_brake_btn.anchor_left = 0.70
	_brake_btn.anchor_right = 0.80
	_brake_btn.anchor_top = 0.74
	_brake_btn.anchor_bottom = 0.98
	add_child(_brake_btn)
	_brake_btn.gui_input.connect(_on_brake_input)

	_gas_btn = _make_button("ГАЗ", COL_PEDAL)
	_gas_btn.anchor_left = 0.81
	_gas_btn.anchor_right = 0.98
	_gas_btn.anchor_top = 0.70
	_gas_btn.anchor_bottom = 0.98
	add_child(_gas_btn)
	_gas_btn.gui_input.connect(_on_gas_input)

	# кнопка вида справа сверху
	_view_btn = _make_button("ВИД", COL_BTN)
	_view_btn.anchor_left = 0.86
	_view_btn.anchor_right = 0.98
	_view_btn.anchor_top = 0.06
	_view_btn.anchor_bottom = 0.16
	add_child(_view_btn)
	_view_btn.gui_input.connect(_on_view_input)

func _make_zone(c: Color) -> Control:
	var p := Panel.new()
	var st := StyleBoxFlat.new()
	st.bg_color = c
	st.set_corner_radius_all(18)
	p.add_theme_stylebox_override("panel", st)
	# пропускаем события к родителю, но получаем свои
	p.mouse_filter = Control.MOUSE_FILTER_STOP
	return p

func _make_button(text: String, c: Color) -> Panel:
	var p := _make_zone(c)
	var l := Label.new()
	l.text = text
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	l.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	l.add_theme_font_size_override("font_size", 20)
	l.add_theme_color_override("font_color", Color(1, 1, 1))
	l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	l.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	p.add_child(l)
	return p

func _process(_delta: float) -> void:
	# положим ползунок по центру зоны руля
	if _steer_zone and _steer_knob:
		var w := _steer_zone.size.x
		var h := _steer_zone.size.y
		var r := h * 0.30
		_steer_knob.size = Vector2(r * 2.0, r * 2.0)
		_steer_knob.position = Vector2(w * 0.5 + steer * (w * 0.5 - r) - r, h * 0.5 - r)

func _on_steer_input(event: InputEvent) -> void:
	if event is InputEventScreenTouch:
		var e := event as InputEventScreenTouch
		if e.pressed:
			_steer_touch = e.index
			_steer_set(e.position.x)
		elif e.index == _steer_touch:
			_steer_touch = -1
			steer = 0.0
			steer_changed.emit(steer)
	elif event is InputEventScreenDrag:
		var e2 := event as InputEventScreenDrag
		if e2.index == _steer_touch:
			_steer_set(e2.position.x)
	# мышь (десктоп-отладка)
	elif event is InputEventMouseButton:
		var m := event as InputEventMouseButton
		if m.pressed:
			_steer_set(m.position.x)
		else:
			steer = 0.0
			steer_changed.emit(steer)
	elif event is InputEventMouseMotion and steer != 0.0:
		_steer_set((event as InputEventMouseMotion).position.x)

func _steer_set(x: float) -> void:
	var w := _steer_zone.size.x
	var t := clampf((x / w - 0.5) * 2.0, -1.0, 1.0)
	steer = t * (0.4 + 0.6 * absf(t))
	steer_changed.emit(steer)

func _on_gas_input(event: InputEvent) -> void:
	var pressed := _is_press(event, _gas_touch)
	if pressed == 1:
		_gas_touch = _event_index(event)
		_gas_btn.self_modulate = COL_ACTIVE
		throttle = 1.0
		throttle_changed.emit(throttle)
	elif pressed == 0 and _is_release(event, _gas_touch):
		_gas_touch = -1
		_gas_btn.self_modulate = Color(1, 1, 1)
		throttle = 0.0
		throttle_changed.emit(throttle)

func _on_brake_input(event: InputEvent) -> void:
	var pressed := _is_press(event, _brake_touch)
	if pressed == 1:
		_brake_touch = _event_index(event)
		_brake_btn.self_modulate = COL_ACTIVE
		brake = 1.0
		brake_changed.emit(brake)
	elif pressed == 0 and _is_release(event, _brake_touch):
		_brake_touch = -1
		_brake_btn.self_modulate = Color(1, 1, 1)
		brake = 0.0
		brake_changed.emit(brake)

func _on_view_input(event: InputEvent) -> void:
	if event is InputEventScreenTouch and (event as InputEventScreenTouch).pressed:
		view_toggled.emit()
	elif event is InputEventMouseButton and (event as InputEventMouseButton).pressed:
		view_toggled.emit()

func _is_press(event: InputEvent, current: int) -> int:
	if event is InputEventScreenTouch:
		var e := event as InputEventScreenTouch
		return 1 if e.pressed and current < 0 else (-1 if not e.pressed else 2)
	if event is InputEventMouseButton:
		var m := event as InputEventMouseButton
		return 1 if m.pressed and current < 0 else 0
	return -1

func _is_release(event: InputEvent, current: int) -> bool:
	if current < 0:
		return false
	if event is InputEventScreenTouch:
		return not (event as InputEventScreenTouch).pressed
	if event is InputEventMouseButton:
		return not (event as InputEventMouseButton).pressed
	return false

func _event_index(event: InputEvent) -> int:
	if event is InputEventScreenTouch:
		return (event as InputEventScreenTouch).index
	return 0
