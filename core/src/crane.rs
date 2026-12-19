use rapier3d::na::Vector3;
use rapier3d::prelude::*;

use crate::straps::Link;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum CraneState {
    Idle,
    ToPick,
    Lower,
    Grab,
    Lift,
    ToBed,
    Settle,
    LowerBed,
    Release,
    Return,
}

pub struct Crane {
    pub hook: RigidBodyHandle,
    pub state: CraneState,
    pub pick: Vector3<f32>,
    pub bed: Vector3<f32>,
    pub cargo: Option<usize>,
    pub timer: f32,
    pub slings: Vec<Link>,
}

impl Crane {
    pub fn is_busy(&self) -> bool {
        self.state != CraneState::Idle
    }
}
