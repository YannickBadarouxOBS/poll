<!--
  This file is part of the Meeds project (https://meeds.io/).

  Copyright (C) 2026 Meeds Association contact@meeds.io

  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU Lesser General Public
  License as published by the Free Software Foundation; either
  version 3 of the License, or (at your option) any later version.
  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
  Lesser General Public License for more details.

  You should have received a copy of the GNU Lesser General Public License
  along with this program; if not, write to the Free Software Foundation,
  Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
-->
<template>
  <!-- One focusable button for the whole group: the click is captured, so that no avatar follows its profile link -->
  <div
    :aria-label="$t('activity.poll.voters.ariaLabel', {0: optionName})"
    class="poll-option-voters"
    role="button"
    tabindex="0"
    @mouseenter="seeAllShown = true"
    @mouseleave="seeAllShown = false"
    @focusin="showSeeAllOnKeyboardFocus"
    @focusout="seeAllShown = false"
    @click.capture.stop.prevent="openVotes"
    @keydown.enter.space.prevent.stop="openVotes">
    <!-- The avatars are only for the eyes: the group is the button above. Both views share the same box, so that showing one never moves the pointer out of the group -->
    <div
      :class="{'poll-option-voters-hidden': seeAllShown}"
      class="poll-option-voters-avatars"
      aria-hidden="true"
      inert>
      <exo-user-avatars-list
        :users="users"
        :default-length="votersCount"
        :max="maxVoters"
        :icon-size="24"
        :popover="false"
        margin-left="ml-n3"
        compact />
    </div>
    <span
      :class="{'poll-option-voters-hidden': !seeAllShown}"
      class="poll-option-voters-see-all text-subtitle-font-size primary--text font-weight-bold text-no-wrap"
      v-text="$t('activity.poll.voters.seeAll')"></span>
  </div>
</template>
<script>
export default {
  props: {
    pollId: {
      type: Number,
      default: null,
    },
    optionName: {
      type: String,
      default: '',
    },
    voters: {
      type: Array,
      default: () => [],
    },
    votersCount: {
      type: Number,
      default: 0,
    },
  },
  data: () => ({
    seeAllShown: false,
    maxVoters: 3,
  }),
  computed: {
    users() {
      return this.voters.map(this.$pollUtils.voterIdentity);
    },
  },
  created() {
    // The last thing the user did, to tell a focus from the keyboard from one given back by a drawer
    this.keyboardWasUsedLast = false;
    document.addEventListener('keydown', this.rememberKeyboard, true);
    document.addEventListener('pointerdown', this.rememberPointer, true);
  },
  beforeDestroy() {
    document.removeEventListener('keydown', this.rememberKeyboard, true);
    document.removeEventListener('pointerdown', this.rememberPointer, true);
  },
  methods: {
    rememberKeyboard() {
      this.keyboardWasUsedLast = true;
    },
    rememberPointer() {
      this.keyboardWasUsedLast = false;
    },
    // The drawer gives the focus back to the group when it closes after a click outside it:
    // that focus is not the keyboard's, and the avatars must show again
    showSeeAllOnKeyboardFocus() {
      this.seeAllShown = this.keyboardWasUsedLast;
    },
    openVotes() {
      // The drawer of the votes is another story: it listens to this event
      document.dispatchEvent(new CustomEvent('poll-votes-drawer-open', {detail: {pollId: this.pollId}}));
    },
  },
};
</script>
