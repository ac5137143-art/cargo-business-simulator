from upgrade_java import sub, M

sub(M, 'String.format(Locale.US, "кузов %d/3   ремни %d", (int) hud[8], (int) hud[2]);',
    'String.format(Locale.US, "кузов %d/3  ремни %d  |  %s %s %d м  %d с", (int) hud[8], (int) hud[2], new String[] {"Деревня", "Восток", "Юг", "Запад"}[(int) hud[12]], new String[] {"↑", "↖", "←", "↙", "↓", "↘", "→", "↗"}[(int) hud[15]], (int) hud[14], (int) hud[13]);')
