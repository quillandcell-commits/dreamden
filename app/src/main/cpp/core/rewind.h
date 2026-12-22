// =============================================================================
//  RewindBuffer — history of save states for "hold to rewind".
//
//  A state is ~27 MB, so only the newest one is stored whole; every older step is
//  an XOR delta against the state after it, with runs of unchanged 8-byte words
//  collapsed. Stepping back = XOR the newest delta into the current state. The oldest steps are dropped when over budget.
// =============================================================================
#pragma once
#include <cstddef>
#include <cstdint>
#include <deque>
#include <vector>

namespace den {

class RewindBuffer {
public:
    explicit RewindBuffer(size_t maxBytes = 96u << 20) : maxBytes_(maxBytes) {}

    void setMaxBytes(size_t b) { maxBytes_ = b; trim(); }
    // Records a new newest state (sizes may differ from one to the next).
    void push(const std::vector<uint8_t>& state);
    // Steps one state back. Writes it to `out` and returns true; false when no
    // older state exists (out then holds the oldest available one, if any).
    bool stepBack(std::vector<uint8_t>& out);
    void clear();

    size_t depth() const { return deltas_.size(); }          // how many steps back are possible
    size_t bytesUsed() const { return deltaBytes_ + current_.size(); }

    // exposed for tests
    static void encodeXor(const uint8_t* a, const uint8_t* b, size_t n, std::vector<uint8_t>& out);
    static bool applyXor(const std::vector<uint8_t>& delta, std::vector<uint8_t>& state);

private:
    void trim();
    size_t maxBytes_;
    std::vector<uint8_t> current_;
    std::deque<std::vector<uint8_t>> deltas_;   // back() = newest
    size_t deltaBytes_ = 0;
    std::vector<uint8_t> scratch_, padded_;
};

}  // namespace den
