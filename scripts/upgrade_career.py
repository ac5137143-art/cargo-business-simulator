from upgrade_java import sub, M, R

sub('GameSurface.java', 'quality = 1;', 'quality = 1;\n    public volatile boolean locked;')
sub(R, 'float throttle = surface.gas ? 1.0f : (surface.reverse ? -1.0f : 0.0f);', 'float throttle = surface.locked ? 0f : surface.gas ? 1.0f : (surface.reverse ? -1.0f : 0.0f);')
sub(M, 'private LinearLayout forkPanel, digPanel;', 'private LinearLayout forkPanel, digPanel;\n    private Career career;')
sub(M, 'Native.hud(hud);', 'Native.hud(hud);\n            if (surface.renderer.ready) { if (career == null) career = new Career(MainActivity.this, prefs, surface); career.tick(hud); }')
