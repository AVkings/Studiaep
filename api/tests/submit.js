'use strict';
const { makeHandler } = require('./core');
module.exports = makeHandler('test_submit', { postOnly: true });
