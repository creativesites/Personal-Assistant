## Paper confetti and floating hearts drawn over the whole screen.
extends Control

const COLOURS := [Color("e85d45"), Color("ffb224"), Color("12a37f"), Color("a07ee0"), Color("4fc4c9"), Color("ff8fb1")]

var _bits: Array = []
var _rng := RandomNumberGenerator.new()

func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	set_anchors_preset(Control.PRESET_FULL_RECT)
	_rng.seed = 41

func rain(count := 130) -> void:
	for i in count:
		_bits.append({
			"p": Vector2(_rng.randf() * size.x, _rng.randf_range(-size.y * 0.55, -30.0)),
			"v": Vector2(_rng.randf_range(-70, 70), _rng.randf_range(260, 560)),
			"a": _rng.randf() * TAU, "spin": _rng.randf_range(-7, 7),
			"s": _rng.randf_range(12, 24), "c": COLOURS[i % COLOURS.size()], "life": 6.0, "heart": false,
		})

func pop(at: Vector2, count := 46) -> void:
	for i in count:
		var angle := _rng.randf_range(-PI, 0.0)
		_bits.append({
			"p": at, "v": Vector2(cos(angle), sin(angle)) * _rng.randf_range(250, 900),
			"a": _rng.randf() * TAU, "spin": _rng.randf_range(-9, 9),
			"s": _rng.randf_range(10, 20), "c": COLOURS[i % COLOURS.size()], "life": 2.2, "heart": false,
		})

func hearts(at: Vector2, count := 8) -> void:
	for i in count:
		_bits.append({
			"p": at + Vector2(_rng.randf_range(-70, 70), _rng.randf_range(-30, 30)),
			"v": Vector2(_rng.randf_range(-40, 40), _rng.randf_range(-260, -150)),
			"a": 0.0, "spin": 0.0, "s": _rng.randf_range(20, 36), "c": Color("e85d45") if i % 3 else Color("ff8fb1"),
			"life": 2.0 + _rng.randf() * 0.6, "heart": true,
		})

func _process(delta: float) -> void:
	if _bits.is_empty():
		return
	for b in _bits:
		b.life -= delta
		if b.heart:
			b.p += b.v * delta + Vector2(sin(b.life * 7.0) * 50.0 * delta, 0)
		else:
			b.v = b.v.lerp(Vector2(sin(b.life * 3.0 + b.s) * 90.0, 340.0), delta * 1.6)
			b.p += b.v * delta
			b.a += b.spin * delta
	_bits = _bits.filter(func(b): return b.life > 0.0 and b.p.y < size.y + 60.0)
	queue_redraw()

func _draw() -> void:
	for b in _bits:
		var fade: float = clampf(b.life * 1.6, 0.0, 1.0)
		if b.heart:
			var s: float = b.s
			var colour := Color(b.c, fade)
			draw_circle(b.p + Vector2(-s * 0.48, 0), s * 0.55, colour)
			draw_circle(b.p + Vector2(s * 0.48, 0), s * 0.55, colour)
			draw_colored_polygon(PackedVector2Array([b.p + Vector2(-s * 0.98, s * 0.22), b.p + Vector2(s * 0.98, s * 0.22), b.p + Vector2(0, s * 1.25)]), colour)
		else:
			draw_set_transform(b.p, b.a, Vector2(1.0, absf(sin(b.a * 1.7)) * 0.75 + 0.25))
			draw_rect(Rect2(-b.s * 0.5, -b.s * 0.32, b.s, b.s * 0.64), Color(b.c, fade))
			draw_set_transform(Vector2.ZERO)
