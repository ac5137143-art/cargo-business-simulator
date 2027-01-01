"""Процедурная генерация всех ассетов игры (.cbt-модели и атлас дерева) в каталог из argv[1].

Использование: python3 scripts/build_assets.py build/stage/assets
"""
import sys

import make_models  # noqa: F401  (модели машины, грузов, дерева)
import make_bike  # noqa: F401  (спортбайк)
