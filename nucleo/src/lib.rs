//! El núcleo de Clavero (3.0).
#![forbid(unsafe_op_in_unsafe_fn)]
#![deny(
    clippy::print_stdout,
    clippy::print_stderr,
    clippy::dbg_macro,
    missing_docs
)]
#![warn(clippy::pedantic)]

pub mod error;
pub mod secreto;

/// La versión del núcleo (la de `Cargo.toml`).
#[must_use]
pub fn version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}
