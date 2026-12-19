use rapier3d::na::Vector3;
use rapier3d::prelude::*;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum CargoKind {
    Furniture,
    Appliance,
    Electronics,
    Construction,
    Glass,
    Food,
    Machinery,
    Vehicle,
}

impl CargoKind {
    /// Условная прочность (калибровка: обычная погрузка почти не бьёт, падение с высоты — бьёт).
    pub fn strength(self) -> f32 {
        match self {
            CargoKind::Furniture => 450.0,
            CargoKind::Appliance => 600.0,
            CargoKind::Electronics => 200.0,
            CargoKind::Construction => 1000.0,
            CargoKind::Glass => 75.0,
            CargoKind::Food => 300.0,
            CargoKind::Machinery => 1250.0,
            CargoKind::Vehicle => 1500.0,
        }
    }

    pub fn color(self) -> [f32; 3] {
        match self {
            CargoKind::Furniture => [0.62, 0.42, 0.22],
            CargoKind::Appliance => [0.85, 0.86, 0.88],
            CargoKind::Electronics => [0.15, 0.35, 0.7],
            CargoKind::Construction => [0.55, 0.5, 0.45],
            CargoKind::Glass => [0.55, 0.85, 0.92],
            CargoKind::Food => [0.85, 0.7, 0.25],
            CargoKind::Machinery => [0.35, 0.4, 0.32],
            CargoKind::Vehicle => [0.7, 0.2, 0.2],
        }
    }
}

pub struct Cargo {
    pub body: RigidBodyHandle,
    #[allow(dead_code)]
    pub collider: ColliderHandle,
    pub dims: Vector3<f32>,
    pub mass: f32,
    pub kind: CargoKind,
    pub damage: f32,
}
