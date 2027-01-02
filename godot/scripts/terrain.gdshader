shader_type spatial;
render_mode diffuse_burley, specular_schlick_ggx;

uniform sampler2D alb_grass : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D alb_dirt : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D alb_sand : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D alb_rock : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D alb_snow : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
uniform sampler2D nrm_grass : hint_normal, filter_linear_mipmap, repeat_enable;
uniform sampler2D nrm_rock : hint_normal, filter_linear_mipmap, repeat_enable;
uniform sampler2D nrm_sand : hint_normal, filter_linear_mipmap, repeat_enable;
uniform float tile = 5.0;
uniform float snow_line = 76.0;
uniform float rock_slope = 0.32;

varying vec3 wpos;
varying vec3 wnrm;

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	wnrm = normalize((MODEL_MATRIX * vec4(NORMAL, 0.0)).xyz);
}

float hash21(vec2 p) {
	return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}
float vnoise(vec2 p) {
	vec2 i = floor(p);
	vec2 f = fract(p);
	f = f * f * (3.0 - 2.0 * f);
	return mix(mix(hash21(i), hash21(i + vec2(1, 0)), f.x),
	           mix(hash21(i + vec2(0, 1)), hash21(i + vec2(1, 1)), f.x), f.y);
}

void fragment() {
	vec2 uv = wpos.xz / tile;
	float h = wpos.y;
	// веса слоёв
	float slope = 1.0 - clamp(wnrm.y, 0.0, 1.0);
	float n1 = vnoise(wpos.xz * 0.035);
	float n2 = vnoise(wpos.xz * 0.11 + 7.0);
	float n3 = vnoise(wpos.xz * 0.42 + 3.0);
	float sand = (1.0 - smoothstep(0.6, 2.6, h)) * (0.55 + 0.45 * n2);
	// биомы по сторонам света: восток — сухой, запад — осенний, юг — холодный
	float desert = smoothstep(1800.0, 3000.0, wpos.x);
	float autumn = smoothstep(1800.0, 3000.0, -wpos.x);
	float cold = smoothstep(1800.0, 3000.0, -wpos.z);
	float snow = smoothstep(snow_line - cold * 30.0, snow_line + 14.0 - cold * 30.0, h + 8.0 * n1);
	float rock = smoothstep(rock_slope, rock_slope + 0.18, slope + 0.10 * n2);
	float dirt = smoothstep(0.52, 0.78, n1 * 0.65 + n2 * 0.35) * (1.0 - snow) * (1.0 - sand);

	// альбедо с каждого слоя (два масштаба для крупных слоёв)
	vec3 c_grass = mix(texture(alb_grass, uv).rgb, texture(alb_grass, uv * 0.23).rgb, 0.45);
	vec3 c_dirt = mix(texture(alb_dirt, uv * 0.8).rgb, texture(alb_dirt, uv * 0.19).rgb, 0.4);
	vec3 c_sand = mix(texture(alb_sand, uv * 1.3).rgb, texture(alb_sand, uv * 0.3).rgb, 0.4);
	vec3 c_rock = mix(texture(alb_rock, uv * 0.9).rgb, texture(alb_rock, uv * 0.22).rgb, 0.4);
	vec3 c_snow = mix(texture(alb_snow, uv * 1.2).rgb, texture(alb_snow, uv * 0.3).rgb, 0.35);

	vec3 col = mix(c_grass, c_dirt, dirt);
	col = mix(col, c_sand, sand);
	col = mix(col, c_rock, rock);
	col = mix(col, c_snow, snow);

	// мелкая детализация: контраст от карты нормалей
	vec3 nd = texture(nrm_rock, uv * 2.6).rgb * 2.0 - 1.0;
	vec3 ns = texture(nrm_sand, uv * 1.6).rgb * 2.0 - 1.0;
	vec3 ng = texture(nrm_grass, uv * 2.0).rgb * 2.0 - 1.0;
	vec2 nxy = ng.xy * 0.6 * (1.0 - rock) * (1.0 - sand);
	nxy += nd.xy * 0.9 * rock;
	nxy += ns.xy * 0.6 * sand;
	// возмущение нормали в мировых осях (террейн почти горизонтальный)
	vec3 wn = normalize(vec3(wnrm.x + nxy.x * 0.55, wnrm.y, wnrm.z - nxy.y * 0.55));
	NORMAL = normalize((VIEW_MATRIX * vec4(wn, 0.0)).xyz);

	// тонировка биомов
	col = mix(col, col * vec3(1.30, 1.08, 0.70), desert);
	col = mix(col, col * vec3(1.10, 0.82, 0.60), autumn);
	col = mix(col, col * vec3(0.92, 1.00, 1.10), cold);

	ALBEDO = col;
	ROUGHNESS = mix(0.92, 0.78, snow);
	METALLIC = 0.0;
	SPECULAR = 0.35;
	AO = clamp(0.75 + 0.25 * wnrm.y, 0.0, 1.0);
}
